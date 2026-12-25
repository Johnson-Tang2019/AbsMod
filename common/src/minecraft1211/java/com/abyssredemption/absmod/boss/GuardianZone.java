package com.abyssredemption.absmod.boss;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;

/** A frozen ground footprint. The server owns the hit test and sends the same shape at wind-up. */
public sealed interface GuardianZone {
    Vec3 origin();
    boolean contains(Vec3 feet);

    record Circle(Vec3 origin, double inner, double outer) implements GuardianZone {
        @Override public boolean contains(Vec3 feet) {
            double radiusSq = feet.subtract(origin).horizontalDistanceSqr();
            return radiusSq >= inner * inner && radiusSq <= outer * outer;
        }
    }

    /** Origin is the source of the hit. Start may be offset for parallel tracks and crossing rays. */
    record Lane(Vec3 origin, Vec3 start, Vec3 axis, double length, double halfWidth) implements GuardianZone {
        @Override public boolean contains(Vec3 feet) {
            var delta = feet.subtract(start);
            double along = delta.dot(axis);
            return along >= 0 && along <= length && Math.abs(delta.x * axis.z - delta.z * axis.x) <= halfWidth;
        }
    }

    record Fan(Vec3 origin, Vec3 axis, double radius, double halfAngle) implements GuardianZone {
        @Override public boolean contains(Vec3 feet) {
            var delta = feet.subtract(origin);
            double distance = delta.horizontalDistance();
            return distance <= radius && delta.dot(axis) >= distance * Math.cos(halfAngle);
        }
    }

    /** Entity metadata is replicated to late trackers too. This payload is never accepted from clients. */
    static CompoundTag encode(List<GuardianZone> shapes) {
        var result = new CompoundTag();
        if (shapes.isEmpty()) return result;
        var elements = new ListTag();
        for (var shape : shapes) {
            var tag = new CompoundTag();
            tag.putDouble("x", shape.origin().x);
            tag.putDouble("y", shape.origin().y);
            tag.putDouble("z", shape.origin().z);
            switch (shape) {
                case Circle circle -> {
                    tag.putString("shape", "circle");
                    tag.putFloat("inner", (float) circle.inner);
                    tag.putFloat("outer", (float) circle.outer);
                }
                case Lane lane -> {
                    tag.putString("shape", "lane");
                    tag.putFloat("u", (float) (lane.start.x - lane.origin.x));
                    tag.putFloat("v", (float) (lane.start.z - lane.origin.z));
                    tag.putFloat("dx", (float) lane.axis.x);
                    tag.putFloat("dz", (float) lane.axis.z);
                    tag.putFloat("length", (float) lane.length);
                    tag.putFloat("width", (float) lane.halfWidth);
                }
                case Fan fan -> {
                    tag.putString("shape", "fan");
                    tag.putFloat("dx", (float) fan.axis.x);
                    tag.putFloat("dz", (float) fan.axis.z);
                    tag.putFloat("radius", (float) fan.radius);
                    tag.putFloat("angle", (float) fan.halfAngle);
                }
            }
            elements.add(tag);
        }
        result.put("areas", elements);
        return result;
    }

    static List<GuardianZone> decode(CompoundTag metadata) {
        var elements = metadata.getList("areas", Tag.TAG_COMPOUND);
        var shapes = new ArrayList<GuardianZone>(elements.size());
        for (int i = 0; i < elements.size(); i++) {
            var tag = elements.getCompound(i);
            var at = new Vec3(tag.getDouble("x"), tag.getDouble("y"), tag.getDouble("z"));
            var axis = new Vec3(tag.getFloat("dx"), 0, tag.getFloat("dz"));
            switch (tag.getString("shape")) {
                case "circle" -> shapes.add(new Circle(at, tag.getFloat("inner"), tag.getFloat("outer")));
                case "lane" -> shapes.add(new Lane(at, at.add(tag.getFloat("u"), 0, tag.getFloat("v")),
                        axis, tag.getFloat("length"), tag.getFloat("width")));
                case "fan" -> shapes.add(new Fan(at, axis, tag.getFloat("radius"), tag.getFloat("angle")));
            }
        }
        return List.copyOf(shapes);
    }
}
