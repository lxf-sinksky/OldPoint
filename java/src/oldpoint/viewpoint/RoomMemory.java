package oldpoint.viewpoint;

import java.util.UUID;
import se.krka.kahlua.vm.KahluaTable;
import zombie.Lua.LuaManager;
import zombie.characters.IsoPlayer;
import zombie.network.GameClient;
import zombie.world.moddata.GlobalModData;

/** Main-thread only. Store the character ID before player serialization, never from OnSave. */
final class RoomMemory {
    private static final String ID = "OldPointRoomOwnerV1";

    private RoomMemory() {}

    static KahluaTable forPlayer(IsoPlayer player) {
        if (GameClient.client) {
            return null;
        }
        return GlobalModData.instance.getOrCreate(ownerKey(player.getModData()));
    }

    static String ownerKey(KahluaTable playerData) {
        Object id = playerData.rawget(ID);
        if (!(id instanceof String value) || value.length() != 36) {
            id = UUID.randomUUID().toString();
            playerData.rawset(ID, id);
        }
        return "OldPointSeenRooms.v1." + id;
    }

    static boolean seen(KahluaTable memory, String cell, long room) {
        return memory != null && memory.rawget(cell) instanceof KahluaTable rooms
                && Boolean.TRUE.equals(rooms.rawget(Long.toString(room)));
    }

    static void mark(KahluaTable memory, String cell, long room) {
        if (memory == null) {
            return;
        }
        Object current = memory.rawget(cell);
        KahluaTable rooms;
        if (current instanceof KahluaTable existing) {
            rooms = existing;
        } else {
            rooms = LuaManager.platform.newTable();
            memory.rawset(cell, rooms);
        }
        String key = Long.toString(room);
        if (!Boolean.TRUE.equals(rooms.rawget(key))) {
            rooms.rawset(key, Boolean.TRUE);
        }
    }
}
