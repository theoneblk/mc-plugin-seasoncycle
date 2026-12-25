package dev.example.seasoncycle.service;

import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Levelled;
import org.bukkit.block.data.type.Farmland;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.block.data.type.Snow;
import org.bukkit.persistence.PersistentDataContainer;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** One chunk (0, 0) with empty loaded chunks beside it, held in memory, with just enough of Bukkit for the engine. */
final class FakeWorld {

    /** @param value layers, leaf distance, crop age, or moisture, depending on the block */
    record Cell(Material type, int value, boolean persistent) {
    }

    final UUID id = UUID.randomUUID();
    final Map<String, Cell> cells = new HashMap<>();
    /** Survives "restarts" in tests that build a second engine on the same world. */
    final Map<Object, Object> chunkData = new HashMap<>();
    boolean neighboursLoaded = true;
    int chunkWrites;
    int chunkReads;
    final PersistentDataContainer container = proxy(PersistentDataContainer.class, (self, method, args) ->
            switch (method.getName()) {
                case "get" -> {
                    chunkReads++;
                    yield chunkData.get(args[0]);
                }
                case "set" -> {
                    chunkWrites++;
                    chunkData.put(args[0], args[2]);
                    yield null;
                }
                case "remove" -> {
                    chunkWrites++;
                    chunkData.remove(args[0]);
                    yield null;
                }
                default -> throw new UnsupportedOperationException(method.getName());
            });
    final Chunk chunk = proxy(Chunk.class, (self, method, args) -> switch (method.getName()) {
        case "getX", "getZ" -> 0;
        case "getWorld" -> world();
        case "getPersistentDataContainer" -> container;
        default -> throw new UnsupportedOperationException(method.getName());
    });
    final World world = proxy(World.class, (self, method, args) -> switch (method.getName()) {
        case "getUID" -> id;
        case "getName" -> "world";
        case "getMaxHeight" -> 320;
        case "getMinHeight" -> -64;
        case "isChunkLoaded" -> {
            int distance = Math.abs((int) args[0]) + Math.abs((int) args[1]);
            yield distance == 0 || distance == 1 && neighboursLoaded;
        }
        case "getLoadedChunks" -> new Chunk[] {chunk};
        case "getChunkAt" -> chunk;
        case "getBlockAt" -> block((int) args[0], (int) args[1], (int) args[2]);
        case "getHighestBlockAt" -> block((int) args[0], highest((int) args[0], (int) args[1]), (int) args[1]);
        case "getHighestBlockYAt" -> highest((int) args[0], (int) args[1]);
        default -> throw new UnsupportedOperationException(method.getName());
    });

    private World world() {
        return world;
    }

    /**
     * Like the server's default heightmap, MOTION_BLOCKING: crops, snow layers and litter do
     * not count, however deep the snow. Checked against Paper 26.1.2.
     */
    private int highest(int x, int z) {
        int y = 100;
        while (y > 0 && !isSolid(type(x, y, z)) && type(x, y, z) != Material.WATER) {
            y--;
        }
        return y;
    }

    private static boolean isSolid(Material type) {
        return switch (type) {
            case AIR, WATER, BUBBLE_COLUMN, SNOW, WHEAT, LEAF_LITTER -> false;
            default -> true;
        };
    }

    void set(int x, int y, int z, Material type, int value) {
        cells.put(x + "," + y + "," + z, new Cell(type, value, false));
    }

    Cell cell(int x, int y, int z) {
        return cells.getOrDefault(x + "," + y + "," + z, new Cell(Material.AIR, 0, false));
    }

    Material type(int x, int y, int z) {
        return cell(x, y, z).type();
    }

    Block block(int x, int y, int z) {
        return proxy(Block.class, (self, method, args) -> switch (method.getName()) {
            case "getWorld" -> world;
            case "getChunk" -> chunk;
            case "getX" -> x;
            case "getY" -> y;
            case "getZ" -> z;
            case "getType" -> type(x, y, z);
            case "isSolid" -> isSolid(type(x, y, z));
            case "getLightFromBlocks" -> (byte) 0;
            case "getBlockData" -> data(cell(x, y, z));
            case "setType" -> {
                Material type = (Material) args[0];
                set(x, y, z, type, type == Material.SNOW ? 1 : type.name().endsWith("LEAVES") ? 7 : 0);
                yield null;
            }
            case "setBlockData" -> {
                cells.put(x + "," + y + "," + z, ((Holder) args[0]).cell());
                yield null;
            }
            default -> throw new UnsupportedOperationException(method.getName());
        });
    }

    interface Holder {
        Cell cell();
    }

    private static BlockData data(Cell initial) {
        Class<?> kind = switch (initial.type()) {
            case SNOW -> Snow.class;
            case WATER -> Levelled.class;
            case FARMLAND -> Farmland.class;
            case WHEAT -> Ageable.class;
            default -> initial.type().name().endsWith("LEAVES") ? Leaves.class : BlockData.class;
        };
        Cell[] cell = {initial};
        return (BlockData) Proxy.newProxyInstance(FakeWorld.class.getClassLoader(),
                new Class<?>[] {kind, Holder.class}, (self, method, args) -> switch (method.getName()) {
                    case "cell" -> cell[0];
                    case "getLayers", "getLevel", "getMoisture", "getAge", "getDistance" -> cell[0].value();
                    case "isPersistent" -> cell[0].persistent();
                    case "getMinimumLayers" -> 1;
                    case "getMaximumLayers" -> 8;
                    case "setLayers", "setMoisture", "setAge", "setDistance" -> {
                        cell[0] = new Cell(cell[0].type(), (int) args[0], cell[0].persistent());
                        yield null;
                    }
                    case "setPersistent" -> {
                        cell[0] = new Cell(cell[0].type(), cell[0].value(), (boolean) args[0]);
                        yield null;
                    }
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(FakeWorld.class.getClassLoader(), new Class<?>[] {type}, handler));
    }
}
