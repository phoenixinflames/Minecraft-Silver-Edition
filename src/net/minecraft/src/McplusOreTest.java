package net.minecraft.src;

/** Self-test (.ores): only ore pixels are marked, and a picture of every ore in a dark room with Dynamic Lights on and off. */
final class McplusOreTest {
    private static int ticks;

    private McplusOreTest() {}

    private static void check(String what, boolean ok) {
        McplusAutoTest.testLine("ores: " + what + (ok ? ": PASS" : ": FAIL"));
    }

    static boolean tick(Minecraft mc) {
        final WorldServer w = mc.getIntegratedServer().worldServerForDimension(0);
        mc.thePlayer.capabilities.isFlying = true;
        mc.thePlayer.motionY = 0.0;
        if (ticks > 60) {
            mc.thePlayer.setPosition(20.5, 152.6, 20.5);
            mc.thePlayer.rotationYaw = 0.0F;
            mc.thePlayer.rotationPitch = 0.0F;
        }
        switch (ticks++) {
            case 0:
                int[] stone = {0xFF707070, 0xFF808080, 0xFF8F8F8F, 0xFF747474};
                int[] ore = {0xFF707070, 0xFF1040C0, 0xFF606060, 0xFFFFFFFF};
                check("marks the blue and the white pixel, not the stone", McplusOreGlow.mark(ore, stone) == 2 && ore[0] == 0xFF707070 && ore[2] == 0xFF606060
                    && ore[1] == (0xFF1040C0 & 0xFFFFFF | 255 - McplusOreGlow.MARK << 24));
                mc.thePlayer.sendChatMessage("/tp 20.5 152 20.5");
                break;
            case 60:
                w.mcplusTasks.add(() -> {
                    int[] ores = {Block.oreGold.blockID, Block.oreIron.blockID, Block.oreLapis.blockID, Block.oreDiamond.blockID, Block.oreRedstone.blockID, Block.oreEmerald.blockID,
                        Block.oreNetherQuartz.blockID, Block.oreCoal.blockID};
                    for (int x = 12; x <= 29; x++) {
                        for (int y = 149; y <= 156; y++) {
                            for (int z = 17; z <= 27; z++) {
                                boolean wall = x == 12 || x == 29 || y == 149 || y == 156 || z == 17 || z == 27;
                                w.setBlock(x, y, z, wall ? Block.stone.blockID : 0, 0, 3);
                            }
                        }
                    }
                    for (int i = 0; i < ores.length; i++) {
                        w.setBlock(13 + i * 2, 152 + i % 2, 27, ores[i], 0, 3);
                    }
                });
                break;
            case 160:
            case 220:
                McplusAutoTest.wantShot = true;
                break;
            case 180:
                McplusOptions.oreLighting = false;
                McplusColorLight.oresChanged();
                mc.renderGlobal.loadRenderers(); // as the option does
                break;
            case 240:
                McplusOptions.oreLighting = true;
                McplusColorLight.oresChanged();
                mc.displayGuiScreen(McplusOptionPages.misc(null));
                break;
            case 250:
                McplusAutoTest.wantShot = true;
                break;
            case 260:
                mc.displayGuiScreen(null);
                return true;
        }
        return false;
    }
}
