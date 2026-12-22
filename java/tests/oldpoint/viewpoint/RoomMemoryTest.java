package oldpoint.viewpoint;

import java.nio.ByteBuffer;
import se.krka.kahlua.j2se.J2SEPlatform;
import se.krka.kahlua.vm.KahluaTable;
import zombie.Lua.LuaManager;

public final class RoomMemoryTest {
    private static KahluaTable reload(KahluaTable table) throws Exception {
        var buffer = ByteBuffer.allocate(2_000_000);
        table.save(buffer);
        buffer.putInt(0x11223344).flip();
        var copy = LuaManager.platform.newTable();
        copy.load(buffer, 250);
        if (buffer.getInt() != 0x11223344 || buffer.hasRemaining()) {
            throw new AssertionError("Misaligned data after table");
        }
        return copy;
    }

    public static void main(String[] args) throws Exception {
        LuaManager.platform = J2SEPlatform.getInstance();
        var player = LuaManager.platform.newTable();
        String owner = RoomMemory.ownerKey(player);
        if (!owner.equals(RoomMemory.ownerKey(reload(player)))
                || owner.equals(RoomMemory.ownerKey(LuaManager.platform.newTable()))) {
            throw new AssertionError("Character identity lost or shared");
        }
        var memory = LuaManager.platform.newTable();
        for (int i = 0; i < 30000; i++) {
            RoomMemory.mark(memory, i / 100 + ":42", Long.MIN_VALUE + i);
        }
        memory = reload(memory);
        for (int i = 0; i < 30000; i++) {
            if (!RoomMemory.seen(memory, i / 100 + ":42", Long.MIN_VALUE + i)
                    || RoomMemory.seen(memory, "300:42", Long.MIN_VALUE + i)) {
                throw new AssertionError("Incorrect cell or room " + i);
            }
        }
        System.out.println("PASS character isolation and 30000 saved rooms");
    }
}
