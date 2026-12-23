package com.farfield.spike;

import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.*;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;

import static org.lwjgl.system.MemoryStack.stackPush;
import static org.lwjgl.vulkan.KHRAccelerationStructure.*;
import static org.lwjgl.vulkan.VK12.*;

/** The view as compacted tracing structures, one a tile, under one top level. */
final class Triangles {
    long tlas, structureBytes, looseBytes;
    double buildMs;
    Gpu.Buf quadBase, quads;
    private final List<Gpu.Buf> kept = new ArrayList<>();

    Triangles(Gpu g, Scene s) {
        int n = s.tiles.length, total = 0;
        int[] base = new int[n];
        for (int i = 0; i < n; i++) { base[i] = total; total += s.tiles[i].count; }
        int[] look = new int[total];
        for (int i = 0; i < n; i++) for (int k = 0; k < s.tiles[i].count; k++) look[base[i] + k] = s.tiles[i].quads[k * 13 + 12];
        quadBase = g.ints(base); quads = g.ints(look);
        kept.add(quadBase); kept.add(quads);
        long[] address = new long[n];
        for (int from = 0; from < n; ) {
            int to = from, q = 0;
            while (to < n && to - from < 128 && (q == 0 || q + s.tiles[to].count < 1_500_000)) q += s.tiles[to++].count;
            batch(g, s, from, to, q, address);
            from = to;
        }
        top(g, s, address);
    }

    private void batch(Gpu g, Scene s, int from, int to, int quads, long[] address) {
        int n = to - from;
        Gpu.Buf vertices = g.upload(quads * 48L, b -> {
            FloatBuffer f = b.asFloatBuffer();
            for (int i = from; i < to; i++) { int[] q = s.tiles[i].quads; for (int k = 0; k < s.tiles[i].count; k++) for (int j = 0; j < 12; j++) f.put(q[k * 13 + j]); }
        });
        Gpu.Buf index = g.upload(quads * 24L, b -> {
            IntBuffer x = b.asIntBuffer();
            for (int i = from; i < to; i++) for (int k = 0; k < s.tiles[i].count; k++) { int v = k * 4; x.put(v).put(v + 1).put(v + 2).put(v).put(v + 2).put(v + 3); }
        });
        VkDevice d = g.device;
        try (MemoryStack st = stackPush()) {
            var geo = VkAccelerationStructureGeometryKHR.calloc(n);
            var info = VkAccelerationStructureBuildGeometryInfoKHR.calloc(n);
            var ranges = VkAccelerationStructureBuildRangeInfoKHR.calloc(n);
            var pr = MemoryUtil.memAllocPointer(n);
            long loose = 0, scratch = 0, at = 0;
            long[] offset = new long[n], scratchAt = new long[n], size = new long[n];
            var sizes = VkAccelerationStructureBuildSizesInfoKHR.calloc(st).sType$Default();
            for (int i = 0; i < n; i++) {
                int count = s.tiles[from + i].count;
                geo.get(i).sType$Default().geometryType(VK_GEOMETRY_TYPE_TRIANGLES_KHR).flags(VK_GEOMETRY_OPAQUE_BIT_KHR);
                var t = geo.get(i).geometry().triangles().sType$Default().vertexFormat(VK_FORMAT_R32G32B32_SFLOAT).vertexStride(12).maxVertex(Math.max(0, count * 4 - 1)).indexType(VK_INDEX_TYPE_UINT32);
                t.vertexData().deviceAddress(vertices.address() + at * 48);
                t.indexData().deviceAddress(index.address() + at * 24);
                info.get(i).sType$Default().type(VK_ACCELERATION_STRUCTURE_TYPE_BOTTOM_LEVEL_KHR).mode(VK_BUILD_ACCELERATION_STRUCTURE_MODE_BUILD_KHR)
                        .flags(VK_BUILD_ACCELERATION_STRUCTURE_PREFER_FAST_TRACE_BIT_KHR | VK_BUILD_ACCELERATION_STRUCTURE_ALLOW_COMPACTION_BIT_KHR)
                        .geometryCount(1).pGeometries(VkAccelerationStructureGeometryKHR.create(geo.address(i), 1));
                vkGetAccelerationStructureBuildSizesKHR(d, VK_ACCELERATION_STRUCTURE_BUILD_TYPE_DEVICE_KHR, info.get(i), st.ints(count * 2), sizes);
                offset[i] = loose; size[i] = sizes.accelerationStructureSize(); scratchAt[i] = scratch;
                loose += size[i] + 255 & ~255L; scratch += sizes.buildScratchSize() + 255 & ~255L;
                ranges.get(i).primitiveCount(count * 2);
                pr.put(i, ranges.address(i));
                at += count;
                if (i % 32 == 31) st.setPointer(st.getPointer());
            }
            looseBytes += loose;
            Gpu.Buf big = g.buffer(loose, 0), work = g.buffer(scratch + 256, 0);
            long workAt = work.address() + 255 & ~255L;
            var handles = MemoryUtil.memAllocLong(n);
            for (int i = 0; i < n; i++) {
                handles.put(i, create(d, big.buffer(), offset[i], size[i], VK_ACCELERATION_STRUCTURE_TYPE_BOTTOM_LEVEL_KHR));
                info.get(i).dstAccelerationStructure(handles.get(i)).scratchData().deviceAddress(workAt + scratchAt[i]);
            }
            var l = st.mallocLong(1);
            Gpu.ok(vkCreateQueryPool(d, VkQueryPoolCreateInfo.calloc(st).sType$Default().queryType(VK_QUERY_TYPE_ACCELERATION_STRUCTURE_COMPACTED_SIZE_KHR).queryCount(n), null, l));
            long query = l.get(0);
            vkResetQueryPool(d, query, 0, n);
            vkResetQueryPool(d, g.queries, 0, 2);
            g.now(cb -> {
                vkCmdWriteTimestamp(cb, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, g.queries, 0);
                vkCmdBuildAccelerationStructuresKHR(cb, info, pr);
                Gpu.barrier(cb);
                vkCmdWriteTimestamp(cb, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, g.queries, 1);
                vkCmdWriteAccelerationStructuresPropertiesKHR(cb, handles, VK_QUERY_TYPE_ACCELERATION_STRUCTURE_COMPACTED_SIZE_KHR, query, 0);
            });
            var t = st.mallocLong(2);
            Gpu.ok(vkGetQueryPoolResults(d, g.queries, 0, 2, t, 8, VK_QUERY_RESULT_64_BIT | VK_QUERY_RESULT_WAIT_BIT));
            buildMs += (t.get(1) - t.get(0)) * g.tick * 1e-6;
            var packed = MemoryUtil.memAllocLong(n);
            Gpu.ok(vkGetQueryPoolResults(d, query, 0, n, packed, 8, VK_QUERY_RESULT_64_BIT | VK_QUERY_RESULT_WAIT_BIT));
            long small = 0;
            long[] to2 = new long[n];
            for (int i = 0; i < n; i++) { offset[i] = small; small += packed.get(i) + 255 & ~255L; }
            Gpu.Buf dense = g.buffer(small, 0);
            kept.add(dense);
            structureBytes += small;
            for (int i = 0; i < n; i++) to2[i] = create(d, dense.buffer(), offset[i], packed.get(i), VK_ACCELERATION_STRUCTURE_TYPE_BOTTOM_LEVEL_KHR);
            g.now(cb -> {
                try (MemoryStack q = stackPush()) {
                    var copy = VkCopyAccelerationStructureInfoKHR.calloc(q).sType$Default().mode(VK_COPY_ACCELERATION_STRUCTURE_MODE_COMPACT_KHR);
                    for (int i = 0; i < n; i++) vkCmdCopyAccelerationStructureKHR(cb, copy.src(handles.get(i)).dst(to2[i]));
                }
            });
            for (int i = 0; i < n; i++) {
                address[from + i] = vkGetAccelerationStructureDeviceAddressKHR(d, VkAccelerationStructureDeviceAddressInfoKHR.calloc(st).sType$Default().accelerationStructure(to2[i]));
                vkDestroyAccelerationStructureKHR(d, handles.get(i), null);
                if (i % 32 == 31) { st.pop(); st.push(); }
            }
            vkDestroyQueryPool(d, query, null);
            g.free(big); g.free(work); g.free(vertices); g.free(index);
            MemoryUtil.memFree(handles); MemoryUtil.memFree(packed); MemoryUtil.memFree(pr); geo.free(); info.free(); ranges.free();
        }
    }

    private static long create(VkDevice d, long buffer, long offset, long size, int type) {
        try (MemoryStack st = stackPush()) {
            var l = st.mallocLong(1);
            Gpu.ok(vkCreateAccelerationStructureKHR(d, VkAccelerationStructureCreateInfoKHR.calloc(st).sType$Default().buffer(buffer).offset(offset).size(size).type(type), null, l));
            return l.get(0);
        }
    }

    private void top(Gpu g, Scene s, long[] address) {
        int n = 0;
        for (Scene.Tile t : s.tiles) if (t.count > 0) n++;
        int count = n;
        Gpu.Buf inst = g.upload(n * 64L, b -> {
            int at = 0;
            for (int i = 0; i < address.length; i++) {
                Scene.Tile t = s.tiles[i];
                if (t.count == 0) continue;
                float[] m = {1, 0, 0, (t.x * 64 << t.level) - s.px, 0, 1, 0, 0, 0, 0, 1, (t.z * 64 << t.level) - s.pz};
                for (int k = 0; k < 12; k++) b.putFloat(at + k * 4, m[k]);
                b.putInt(at + 48, i | 0xFF000000).putInt(at + 52, 0).putLong(at + 56, address[i]);
                at += 64;
            }
        });
        try (MemoryStack st = stackPush()) {
            var geo = VkAccelerationStructureGeometryKHR.calloc(1, st).sType$Default().geometryType(VK_GEOMETRY_TYPE_INSTANCES_KHR).flags(VK_GEOMETRY_OPAQUE_BIT_KHR);
            geo.get(0).geometry().instances().sType$Default().data().deviceAddress(inst.address());
            var info = VkAccelerationStructureBuildGeometryInfoKHR.calloc(1, st);
            info.get(0).sType$Default().type(VK_ACCELERATION_STRUCTURE_TYPE_TOP_LEVEL_KHR).flags(VK_BUILD_ACCELERATION_STRUCTURE_PREFER_FAST_TRACE_BIT_KHR)
                    .mode(VK_BUILD_ACCELERATION_STRUCTURE_MODE_BUILD_KHR).geometryCount(1).pGeometries(geo);
            var sizes = VkAccelerationStructureBuildSizesInfoKHR.calloc(st).sType$Default();
            vkGetAccelerationStructureBuildSizesKHR(g.device, VK_ACCELERATION_STRUCTURE_BUILD_TYPE_DEVICE_KHR, info.get(0), st.ints(n), sizes);
            Gpu.Buf b = g.buffer(sizes.accelerationStructureSize(), 0), work = g.buffer(sizes.buildScratchSize() + 256, 0);
            kept.add(b);
            tlas = create(g.device, b.buffer(), 0, sizes.accelerationStructureSize(), VK_ACCELERATION_STRUCTURE_TYPE_TOP_LEVEL_KHR);
            info.get(0).dstAccelerationStructure(tlas).scratchData().deviceAddress(work.address() + 255 & ~255L);
            var range = VkAccelerationStructureBuildRangeInfoKHR.calloc(1, st).primitiveCount(count);
            g.now(cb -> vkCmdBuildAccelerationStructuresKHR(cb, info, st.pointers(range.address())));
            tlas = vkGetAccelerationStructureDeviceAddressKHR(g.device, VkAccelerationStructureDeviceAddressInfoKHR.calloc(st).sType$Default().accelerationStructure(tlas));
            g.free(work); g.free(inst);
        }
    }

    long bytes() { return kept.stream().mapToLong(Gpu.Buf::size).sum(); }
    void free(Gpu g) { kept.forEach(g::free); }
}
