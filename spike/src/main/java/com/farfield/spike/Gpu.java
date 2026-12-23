package com.farfield.spike;

import org.lwjgl.PointerBuffer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.util.shaderc.Shaderc;
import org.lwjgl.vulkan.*;

import java.nio.ByteBuffer;
import java.util.function.Consumer;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.KHRAccelerationStructure.*;
import static org.lwjgl.vulkan.VK12.*;

/** The little of Vulkan a drawing test needs: buffers by address, compute pipelines, one queue, times. */
final class Gpu implements AutoCloseable {
    record Buf(long buffer, long memory, long address, long size, long mapped) {}

    final VkInstance instance;
    final VkPhysicalDevice physical;
    final VkDevice device;
    final VkQueue queue;
    final long pool, queries, layout;
    final float tick;
    final String name;
    private final VkPhysicalDeviceMemoryProperties memory = VkPhysicalDeviceMemoryProperties.calloc();
    long used;

    Gpu() {
        try (MemoryStack s = stackPush()) {
            PointerBuffer p = s.mallocPointer(1);
            var app = VkApplicationInfo.calloc(s).sType$Default().apiVersion(VK_API_VERSION_1_2);
            ok(vkCreateInstance(VkInstanceCreateInfo.calloc(s).sType$Default().pApplicationInfo(app), null, p));
            instance = new VkInstance(p.get(0), VkInstanceCreateInfo.calloc(s).sType$Default().pApplicationInfo(app));
            var n = s.mallocInt(1);
            vkEnumeratePhysicalDevices(instance, n, null);
            PointerBuffer all = s.mallocPointer(n.get(0));
            vkEnumeratePhysicalDevices(instance, n, all);
            VkPhysicalDevice best = null;
            var props = VkPhysicalDeviceProperties.calloc(s);
            for (int i = 0; i < all.capacity(); i++) {
                var d = new VkPhysicalDevice(all.get(i), instance);
                vkGetPhysicalDeviceProperties(d, props);
                if (best == null || props.deviceType() == VK_PHYSICAL_DEVICE_TYPE_DISCRETE_GPU) best = d;
            }
            physical = best;
            vkGetPhysicalDeviceProperties(physical, props);
            tick = props.limits().timestampPeriod();
            name = props.deviceNameString();
            vkGetPhysicalDeviceMemoryProperties(physical, memory);
            // family 0 draws and computes on every desktop card
            var q = VkDeviceQueueCreateInfo.calloc(1, s).sType$Default().queueFamilyIndex(0).pQueuePriorities(s.floats(1));
            var f12 = VkPhysicalDeviceVulkan12Features.calloc(s).sType$Default().bufferDeviceAddress(true).scalarBlockLayout(true).hostQueryReset(true);
            var f11 = VkPhysicalDeviceVulkan11Features.calloc(s).sType$Default().storageBuffer16BitAccess(true).pNext(f12.address());
            var as = VkPhysicalDeviceAccelerationStructureFeaturesKHR.calloc(s).sType$Default().accelerationStructure(true).pNext(f11.address());
            var rq = VkPhysicalDeviceRayQueryFeaturesKHR.calloc(s).sType$Default().rayQuery(true).pNext(as.address());
            var f = VkPhysicalDeviceFeatures2.calloc(s).sType$Default().pNext(rq.address());
            f.features().shaderInt64(true).shaderInt16(true);
            var ext = s.pointers(s.UTF8("VK_KHR_acceleration_structure"), s.UTF8("VK_KHR_ray_query"), s.UTF8("VK_KHR_deferred_host_operations"));
            var ci = VkDeviceCreateInfo.calloc(s).sType$Default().pNext(f.address()).pQueueCreateInfos(q).ppEnabledExtensionNames(ext);
            ok(vkCreateDevice(physical, ci, null, p));
            device = new VkDevice(p.get(0), physical, ci, VK_API_VERSION_1_2);
            vkGetDeviceQueue(device, 0, 0, p);
            queue = new VkQueue(p.get(0), device);
            var l = s.mallocLong(1);
            ok(vkCreateCommandPool(device, VkCommandPoolCreateInfo.calloc(s).sType$Default().queueFamilyIndex(0), null, l));
            pool = l.get(0);
            ok(vkCreateQueryPool(device, VkQueryPoolCreateInfo.calloc(s).sType$Default().queryType(VK_QUERY_TYPE_TIMESTAMP).queryCount(256), null, l));
            queries = l.get(0);
            var push = VkPushConstantRange.calloc(1, s).stageFlags(VK_SHADER_STAGE_COMPUTE_BIT).size(8);
            ok(vkCreatePipelineLayout(device, VkPipelineLayoutCreateInfo.calloc(s).sType$Default().pPushConstantRanges(push), null, l));
            layout = l.get(0);
        }
    }

    static void ok(int r) { if (r != VK_SUCCESS) throw new IllegalStateException("Vulkan error " + r); }

    private static final int USAGE = VK_BUFFER_USAGE_STORAGE_BUFFER_BIT | VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT | VK_BUFFER_USAGE_TRANSFER_SRC_BIT | VK_BUFFER_USAGE_TRANSFER_DST_BIT
            | VK_BUFFER_USAGE_ACCELERATION_STRUCTURE_STORAGE_BIT_KHR | VK_BUFFER_USAGE_ACCELERATION_STRUCTURE_BUILD_INPUT_READ_ONLY_BIT_KHR;

    /** host: 0 on the card, 1 written by the processor, 2 read by it. */
    Buf buffer(long size, int host) {
        try (MemoryStack s = stackPush()) {
            var l = s.mallocLong(1);
            size = Math.max(size, 256);
            ok(vkCreateBuffer(device, VkBufferCreateInfo.calloc(s).sType$Default().size(size).usage(USAGE), null, l));
            long b = l.get(0);
            var need = VkMemoryRequirements.calloc(s);
            vkGetBufferMemoryRequirements(device, b, need);
            int want = host == 0 ? VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT : VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT | (host == 2 ? VK_MEMORY_PROPERTY_HOST_CACHED_BIT : 0);
            int type = -1;
            for (int i = 0; i < memory.memoryTypeCount() && type < 0; i++)
                if ((need.memoryTypeBits() >> i & 1) != 0 && (memory.memoryTypes(i).propertyFlags() & want) == want) type = i;
            var flags = VkMemoryAllocateFlagsInfo.calloc(s).sType$Default().flags(VK_MEMORY_ALLOCATE_DEVICE_ADDRESS_BIT);
            ok(vkAllocateMemory(device, VkMemoryAllocateInfo.calloc(s).sType$Default().pNext(flags.address()).allocationSize(need.size()).memoryTypeIndex(type), null, l));
            long m = l.get(0), mapped = 0;
            ok(vkBindBufferMemory(device, b, m, 0));
            if (host != 0) { var p = s.mallocPointer(1); ok(vkMapMemory(device, m, 0, size, 0, p)); mapped = p.get(0); } else used += size;
            return new Buf(b, m, vkGetBufferDeviceAddress(device, VkBufferDeviceAddressInfo.calloc(s).sType$Default().buffer(b)), size, mapped);
        }
    }

    void free(Buf b) {
        vkDestroyBuffer(device, b.buffer, null);
        vkFreeMemory(device, b.memory, null);
        if (b.mapped == 0) used -= b.size;
    }

    Buf upload(long size, Consumer<ByteBuffer> fill) {
        if (size > Integer.MAX_VALUE) throw new IllegalArgumentException("too large: " + size);
        Buf from = buffer(size, 1), to = buffer(size, 0);
        fill.accept(MemoryUtil.memByteBuffer(from.mapped, (int) from.size));
        now(cb -> { try (MemoryStack s = stackPush()) { vkCmdCopyBuffer(cb, from.buffer, to.buffer, VkBufferCopy.calloc(1, s).size(from.size)); } });
        free(from);
        return to;
    }

    Buf ints(int[] v) { return upload(v.length * 4L, b -> b.asIntBuffer().put(v)); }
    Buf shorts(short[] v) { return upload(v.length * 2L, b -> b.asShortBuffer().put(v)); }

    void now(Consumer<VkCommandBuffer> what) {
        try (MemoryStack s = stackPush()) {
            PointerBuffer p = s.mallocPointer(1);
            ok(vkAllocateCommandBuffers(device, VkCommandBufferAllocateInfo.calloc(s).sType$Default().commandPool(pool).level(VK_COMMAND_BUFFER_LEVEL_PRIMARY).commandBufferCount(1), p));
            var cb = new VkCommandBuffer(p.get(0), device);
            ok(vkBeginCommandBuffer(cb, VkCommandBufferBeginInfo.calloc(s).sType$Default().flags(VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT)));
            what.accept(cb);
            ok(vkEndCommandBuffer(cb));
            ok(vkQueueSubmit(queue, VkSubmitInfo.calloc(s).sType$Default().pCommandBuffers(p), 0));
            ok(vkQueueWaitIdle(queue));
            vkFreeCommandBuffers(device, pool, p);
        }
    }

    static void barrier(VkCommandBuffer cb) {
        try (MemoryStack s = stackPush()) {
            var b = VkMemoryBarrier.calloc(1, s).sType$Default().srcAccessMask(VK_ACCESS_MEMORY_WRITE_BIT).dstAccessMask(VK_ACCESS_MEMORY_READ_BIT | VK_ACCESS_MEMORY_WRITE_BIT);
            vkCmdPipelineBarrier(cb, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, 0, b, null, null);
        }
    }

    long pipeline(String source, String... defines) {
        long c = Shaderc.shaderc_compiler_initialize(), o = Shaderc.shaderc_compile_options_initialize();
        Shaderc.shaderc_compile_options_set_target_env(o, Shaderc.shaderc_target_env_vulkan, Shaderc.shaderc_env_version_vulkan_1_2);
        Shaderc.shaderc_compile_options_set_optimization_level(o, Shaderc.shaderc_optimization_level_performance);
        for (String d : defines) { String[] kv = d.split("="); Shaderc.shaderc_compile_options_add_macro_definition(o, kv[0], kv.length > 1 ? kv[1] : "1"); }
        long r = Shaderc.shaderc_compile_into_spv(c, source, Shaderc.shaderc_compute_shader, "far.comp", "main", o);
        if (Shaderc.shaderc_result_get_compilation_status(r) != 0) throw new IllegalStateException(Shaderc.shaderc_result_get_error_message(r));
        try (MemoryStack s = stackPush()) {
            var l = s.mallocLong(1);
            ok(vkCreateShaderModule(device, VkShaderModuleCreateInfo.calloc(s).sType$Default().pCode(Shaderc.shaderc_result_get_bytes(r)), null, l));
            var ci = VkComputePipelineCreateInfo.calloc(1, s).sType$Default().layout(layout);
            ci.stage().sType$Default().stage(VK_SHADER_STAGE_COMPUTE_BIT).module(l.get(0)).pName(s.UTF8("main"));
            ok(vkCreateComputePipelines(device, 0, ci, null, l));
            return l.get(0);
        }
    }

    void dispatch(VkCommandBuffer cb, long pipeline, long params, int w, int h) {
        try (MemoryStack s = stackPush()) {
            vkCmdBindPipeline(cb, VK_PIPELINE_BIND_POINT_COMPUTE, pipeline);
            vkCmdPushConstants(cb, layout, VK_SHADER_STAGE_COMPUTE_BIT, 0, s.longs(params));
            vkCmdDispatch(cb, (w + 7) / 8, (h + 7) / 8, 1);
        }
    }

    /** Median GPU milliseconds of one dispatch, the card kept busy between them. */
    double time(long pipeline, long params, int w, int h, int runs) {
        double[] ms = new double[runs];
        int batch = 20;
        for (int done = 0; done < runs + batch; done += batch) {    // the first batch only wakes the card up
            vkResetQueryPool(device, queries, 0, 256);
            now(cb -> {
                for (int i = 0; i < batch; i++) {
                    vkCmdWriteTimestamp(cb, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, queries, i * 2);
                    dispatch(cb, pipeline, params, w, h);
                    vkCmdWriteTimestamp(cb, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, queries, i * 2 + 1);
                    barrier(cb);
                }
            });
            try (MemoryStack s = stackPush()) {
                var t = s.mallocLong(batch * 2);
                ok(vkGetQueryPoolResults(device, queries, 0, batch * 2, t, 8, VK_QUERY_RESULT_64_BIT));   // no waiting: a lost card would hang here
                for (int i = 0; i < batch && done >= batch && done - batch + i < runs; i++) ms[done - batch + i] = (t.get(i * 2 + 1) - t.get(i * 2)) * tick * 1e-6;
            }
        }
        java.util.Arrays.sort(ms);
        return ms[runs / 2];
    }

    int[] read(Buf b, int n) {
        Buf h = buffer(n * 4L, 2);
        now(cb -> { try (MemoryStack s = stackPush()) { barrier(cb); vkCmdCopyBuffer(cb, b.buffer, h.buffer, VkBufferCopy.calloc(1, s).size(n * 4L)); } });
        int[] v = new int[n];
        MemoryUtil.memIntBuffer(h.mapped, n).get(v);
        free(h);
        return v;
    }

    @Override public void close() { vkDeviceWaitIdle(device); vkDestroyDevice(device, null); vkDestroyInstance(instance, null); }
}
