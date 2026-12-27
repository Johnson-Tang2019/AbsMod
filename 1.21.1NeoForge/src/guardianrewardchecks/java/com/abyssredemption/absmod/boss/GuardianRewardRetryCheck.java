package com.abyssredemption.absmod.boss;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.List;
import net.minecraft.nbt.*;
import net.minecraft.world.entity.player.Player;

/** Only exercises the retry gate. No award, item insertion, world or player save. */
public final class GuardianRewardRetryCheck {
    private static final String KEY = "absmod:pending_guardian_trophies";
    private static final String SAVED = Player.PERSISTED_NBT_TAG;
    private static final String INBOX = "absmod:guardian_inbox";
    private static int protectedQueues;

    private static CompoundTag reload(CompoundTag root) throws Exception {
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            NbtIo.write(root, out);
        }
        try (var in = new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            return NbtIo.read(in);
        }
    }

    private static CompoundTag player(Tag queue) {
        var root = new CompoundTag();
        var saved = new CompoundTag();
        saved.putLong("absmod:mastery_ready", 7232L);
        saved.putString("extension:other", "keep");
        if (queue != null) saved.put(KEY, queue);
        root.put(SAVED, saved);
        return root;
    }

    private static void require(boolean state) {
        if (!state) throw new AssertionError();
    }

    private static void untouched(Tag tag) throws Exception {
        var original = player(tag);
        var root = reload(original);
        for (int attempt = 0; attempt < 4; ++attempt) {
            var saved = root.getCompound(SAVED);
            // The old gate would try to delete every one of these tags.
            require(saved.contains(KEY) && saved.getList(KEY, Tag.TAG_STRING).isEmpty());
            require(GuardianRewards.retryQueue(saved) == null);
            require(root.equals(original));
            root = reload(root);
        }
        fallback(root);
        ++protectedQueues;
    }

    private static void fallback(CompoundTag data) throws Exception {
        var before = data.copy();
        var original = data.get(SAVED).copy();
        require(GuardianRewards.reserve(data, "bell_hare_crest"));
        require(GuardianRewards.reserve(data, "bell_hare_crest"));
        var roundTrip = reload(data);
        require(original.equals(roundTrip.get(SAVED)));
        var batch = roundTrip.getList(INBOX, Tag.TAG_STRING);
        require(batch.size() == 2 && "bell_hare_crest".equals(batch.getString(0))
                && batch.get(0).equals(batch.get(1)));
        var replacement = player(null);
        GuardianRewards.copyInbox(roundTrip, replacement);
        GuardianRewards.copyInbox(roundTrip, replacement);
        require(batch.equals(replacement.get(INBOX)) && replacement.get(INBOX) != batch);
        batch.remove(1);
        require(replacement.getList(INBOX, Tag.TAG_STRING).size() == 2);
        var later = before.copy();
        later.putInt(INBOX, 44);
        var blocked = later.copy();
        GuardianRewards.copyInbox(roundTrip, later);
        require(!GuardianRewards.reserve(later, "moonveil_heart") && later.equals(blocked));
    }

    public static void main(String[] args) throws Exception {
        var extension = new CompoundTag();
        extension.putInt("future", 2);
        var future = new ListTag();
        future.add(extension);
        for (Tag value : List.<Tag>of(ByteTag.valueOf((byte) 1), ShortTag.valueOf((short) 2),
                IntTag.valueOf(3), LongTag.valueOf(4), FloatTag.valueOf(5), DoubleTag.valueOf(6),
                new ByteArrayTag(new byte[]{7}), StringTag.valueOf("unknown"), future,
                extension, new IntArrayTag(new int[]{11}), new LongArrayTag(new long[]{12}))) {
            if (!(value instanceof ListTag)) untouched(value);
            if (!(value instanceof StringTag)) {
                var wrongElement = new ListTag();
                wrongElement.add(value);
                untouched(wrongElement);
            }
        }
        var malformed = new CompoundTag();
        malformed.putString(SAVED, "future-player");
        fallback(malformed);
        var fresh = new CompoundTag();
        require(GuardianRewards.reserve(fresh, "moonveil_heart"));
        require(GuardianRewards.reserve(fresh, "bell_hare_crest"));
        var regular = reload(fresh).getCompound(SAVED).getList(KEY, Tag.TAG_STRING);
        require(!fresh.contains(INBOX) && regular.size() == 2
                && "moonveil_heart".equals(regular.getString(0)) && "bell_hare_crest".equals(regular.getString(1)));
        var blank = player(null);
        require(GuardianRewards.retryQueue(blank.getCompound(SAVED)) == null && player(null).equals(blank));
        var empty = player(new ListTag());
        require(GuardianRewards.retryQueue(empty.getCompound(SAVED)) == null && blank.equals(empty));

        var ids = new ListTag();
        ids.add(StringTag.valueOf("alpha"));
        ids.add(StringTag.valueOf("beta"));
        ids.add(StringTag.valueOf("beta"));
        var prior = player(ids);
        var saved = reload(prior).getCompound(SAVED);
        for (int i = 0; i < 3; ++i) {
            var actual = GuardianRewards.retryQueue(saved);
            require(actual == saved.get(KEY));
            require(actual.size() == 3 && saved.equals(prior.getCompound(SAVED)));
        }
        // Model one successful delivery by the unmodified caller, then retry from persisted NBT.
        var ready = GuardianRewards.retryQueue(saved);
        ready.remove(ready.size() - 1);
        var next = GuardianRewards.retryQueue(reload(saved));
        require(next != null && next.size() == 2);
        require(next.getString(0).equals("alpha") && next.getString(1).equals("beta"));
        System.out.println("GUARDIAN_RETRY_OK protected=" + protectedQueues + " retries=4 valid=3 recovery=" + (protectedQueues + 1));
    }
}
