package com.example.fpvdrone;

import net.minecraft.block.Block;
import net.minecraft.block.Blocks;

import java.util.ArrayList;
import java.util.List;

public class Defs {
    // roof: потолок (null = открытый), soil: сколько земли над потолком
    public record Trench(String name, int width, int depth, Block wall, Block floor, Block roof, int soil, Block parapet) {}

    private static final Block WOOD = Blocks.SPRUCE_PLANKS, LOG = Blocks.SPRUCE_LOG;
    public static final Trench[] TRENCHES = {
            new Trench("Обычный", 2, 2, WOOD, WOOD, null, 0, Blocks.SMOOTH_SANDSTONE_SLAB),
            new Trench("Широкий", 4, 2, WOOD, WOOD, null, 0, Blocks.SMOOTH_SANDSTONE_SLAB),
            new Trench("Глубокий", 2, 4, LOG, WOOD, null, 0, Blocks.SMOOTH_SANDSTONE_SLAB),
            new Trench("С деревянным потолком", 3, 3, WOOD, WOOD, LOG, 0, null),
            new Trench("Подземный ход", 3, 5, LOG, WOOD, LOG, 2, null),
            new Trench("Бетонный", 3, 3, Blocks.LIGHT_GRAY_CONCRETE, Blocks.STONE, Blocks.SMOOTH_STONE, 0, null),
            new Trench("Мешки с песком", 2, 2, Blocks.SANDSTONE, Blocks.COARSE_DIRT, null, 0, Blocks.SANDSTONE),
            new Trench("Каменный", 3, 2, Blocks.COBBLESTONE, Blocks.GRAVEL, null, 0, Blocks.COBBLESTONE_SLAB),
            new Trench("Земляной", 2, 2, Blocks.COARSE_DIRT, Blocks.MUD, null, 0, null),
            new Trench("Противотанковый ров", 5, 3, Blocks.COARSE_DIRT, Blocks.MUD, null, 0, null),
    };
    public static final String[] BUNKERS = {"Малый", "Большой", "Глубокий подземный"};

    public record Box(Block block, float x, float y, float z, float w, float h, float l, boolean turret) {}
    public record Obj(String name, float width, float height, float hp, float power, boolean fire,
                      boolean gun, List<Box> boxes) {}

    private static final Block G = Blocks.GREEN_TERRACOTTA, D = Blocks.GREEN_CONCRETE, K = Blocks.BLACK_CONCRETE,
            GL = Blocks.TINTED_GLASS, R = Blocks.RED_CONCRETE, I = Blocks.IRON_BLOCK, S = Blocks.SANDSTONE;

    private static Box b(Block k, double x, double y, double z, double w, double h, double l) {
        return new Box(k, (float) x, (float) y, (float) z, (float) w, (float) h, (float) l, false);
    }
    private static Box t(Block k, double x, double y, double z, double w, double h, double l) {
        return new Box(k, (float) x, (float) y, (float) z, (float) w, (float) h, (float) l, true);
    }
    // колёса по бокам и корпус
    private static List<Box> car(double len, int axles, Box... extra) {
        List<Box> out = new ArrayList<>();
        for (int i = 0; i < axles; i++) {
            double z = -len / 2 + 0.4 + i * (len - 0.8) / (axles - 1);
            out.add(b(K, -0.95, 0, z, 0.35, 0.7, 0.7));
            out.add(b(K, 0.95, 0, z, 0.35, 0.7, 0.7));
        }
        out.add(b(G, 0, 0.4, 0, 1.7, 0.6, len));
        out.addAll(List.of(extra));
        return out;
    }
    private static List<Box> tracked(Box... extra) {
        List<Box> out = new ArrayList<>(List.of(b(K, -1.1, 0, 0, 0.5, 0.7, 4), b(K, 1.1, 0, 0, 0.5, 0.7, 4),
                b(G, 0, 0.4, 0, 1.8, 0.7, 3.8)));
        out.addAll(List.of(extra));
        return out;
    }
    private static Box[] gun(double y) {
        return new Box[]{t(D, 0, y, 0, 0.6, 0.35, 0.6), t(K, 0, y + 0.15, 0.7, 0.12, 0.12, 1.1)};
    }
    private static Obj o(String n, double w, double h, int hp, int pow, boolean fire, boolean gun, List<Box> boxes) {
        return new Obj(n, (float) w, (float) h, hp, pow, fire, gun, boxes);
    }

    public static final Obj[] OBJECTS = {
            // техника
            o("Джип с турелью", 2.2, 2, 20, 3, false, true, car(3, 2, b(D, 0, 1, -0.3, 1.6, 0.6, 1.6), gun(1.6)[0], gun(1.6)[1])),
            o("Пикап с пулемётом", 2.2, 2, 16, 3, false, true, car(3.4, 2, b(GL, 0, 1, 0.6, 1.6, 0.7, 1), gun(1.1)[0], gun(1.1)[1])),
            o("Грузовик", 2.4, 2.4, 22, 3, true, false, car(4.4, 3, b(D, 0, 1, 1.6, 1.7, 1.1, 1.1), b(S, 0, 1, -0.6, 1.8, 1.2, 3))),
            o("БТР", 2.6, 2.2, 35, 3, false, true, car(4.4, 4, b(D, 0, 1, 0, 1.7, 0.6, 3.6), gun(1.6)[0], gun(1.6)[1])),
            o("БМП", 2.8, 2.2, 40, 4, true, true, tracked(b(D, 0, 1.1, -0.4, 1.6, 0.4, 2), gun(1.5)[0], gun(1.5)[1])),
            o("Танк", 3, 2.4, 60, 4, true, true, tracked(t(D, 0, 1.1, -0.2, 1.7, 0.7, 1.9), t(D, 0, 1.35, 2, 0.25, 0.25, 2.6))),
            o("САУ", 3, 2.6, 40, 5, true, false, tracked(b(D, 0, 1.1, -0.8, 1.9, 1.1, 2), b(D, 0, 1.6, 1.4, 0.3, 0.3, 3.2))),
            o("РСЗО", 2.4, 2.6, 25, 7, true, false, car(4.4, 3, b(D, 0, 1, 1.6, 1.7, 1, 1.1), b(K, 0, 1.3, -0.8, 1.6, 0.9, 2.4))),
            o("Бензовоз", 2.4, 2.4, 14, 6, true, false, car(4.4, 3, b(D, 0, 1, 1.6, 1.7, 1.1, 1.1), b(I, 0, 1, -0.6, 1.5, 1.3, 3))),
            o("Машина РЭБ", 2.4, 3.2, 18, 3, false, false, car(3.6, 2, b(D, 0, 1, 0, 1.7, 0.9, 2.6), b(K, 0, 1.9, -0.6, 0.1, 1.4, 0.1), b(I, 0, 3.1, -0.6, 1, 0.15, 0.3))),
            // цели и боеприпасы
            o("Ящик боеприпасов", 1, 0.7, 4, 5, false, false, List.of(b(D, 0, 0, 0, 1, 0.6, 0.7), b(Blocks.YELLOW_CONCRETE, 0, 0.6, 0, 0.9, 0.08, 0.2))),
            o("Склад боеприпасов", 2.4, 1.6, 8, 8, true, false, List.of(b(D, -0.6, 0, 0, 1, 0.8, 2), b(D, 0.6, 0, 0, 1, 0.8, 2), b(G, 0, 0.8, 0, 1.2, 0.7, 1.6))),
            o("Бочки с топливом", 1.6, 1.2, 4, 4, true, false, List.of(b(R, -0.4, 0, 0, 0.7, 1.1, 0.7), b(R, 0.4, 0, 0.2, 0.7, 1.1, 0.7))),
            o("Снаряды", 1.4, 0.6, 3, 6, false, false, List.of(b(Blocks.GOLD_BLOCK, -0.4, 0, 0, 0.25, 0.25, 1), b(Blocks.GOLD_BLOCK, 0, 0, 0, 0.25, 0.25, 1), b(Blocks.GOLD_BLOCK, 0.4, 0, 0, 0.25, 0.25, 1))),
            o("Миномёт", 1.2, 1.3, 8, 3, false, false, List.of(b(I, 0, 0, 0, 0.9, 0.12, 0.9), b(K, 0, 0.1, 0, 0.25, 1.2, 0.25))),
            o("Пушка", 2.2, 1.5, 18, 3, false, false, List.of(b(K, -0.8, 0, 0, 0.25, 0.8, 0.8), b(K, 0.8, 0, 0, 0.25, 0.8, 0.8), b(G, 0, 0.5, 0, 1.4, 0.8, 0.3), b(D, 0, 0.8, 1.1, 0.25, 0.25, 2.4))),
            o("Радар", 2, 3, 12, 3, false, false, List.of(b(I, 0, 0, 0, 0.4, 2, 0.4), b(Blocks.WHITE_CONCRETE, 0, 1.8, 0, 2, 1.2, 0.2))),
            o("Генератор", 1.4, 1.1, 8, 4, true, false, List.of(b(Blocks.YELLOW_TERRACOTTA, 0, 0, 0, 1.3, 0.9, 0.8), b(K, 0.4, 0.9, 0, 0.2, 0.3, 0.2))),
            o("Палатка штаба", 3, 2, 10, 2, true, false, List.of(b(Blocks.GREEN_WOOL, 0, 0, 0, 2.8, 1.2, 3), b(Blocks.GREEN_WOOL, 0, 1.2, 0, 1.6, 0.6, 3))),
            o("Вышка", 2, 5, 20, 2, false, false, List.of(b(LOG, -0.7, 0, -0.7, 0.3, 4, 0.3), b(LOG, 0.7, 0, -0.7, 0.3, 4, 0.3), b(LOG, -0.7, 0, 0.7, 0.3, 4, 0.3), b(LOG, 0.7, 0, 0.7, 0.3, 4, 0.3), b(WOOD, 0, 4, 0, 2, 0.3, 2))),
            // разведчик (всегда последний)
            o("Разведчик", 2, 0.6, 6, 2, false, false, List.of(b(I, 0, 0.2, 0, 0.3, 0.3, 2), b(Blocks.WHITE_CONCRETE, 0, 0.35, 0.2, 3.4, 0.08, 0.5), b(K, 0, 0.35, -0.9, 1.2, 0.08, 0.3))),
    };
    public static final int RECON = OBJECTS.length - 1;
}
