package com.stylesense.app;

/** Offline contract checks for the native try-on client; never calls the network or GenAPI. */
public final class TryOnContractTest {
    public static void main(String[] args) {
        assertEquals("top", TryOnClient.roleFor("T"));
        assertEquals("bottom", TryOnClient.roleFor("B"));
        assertEquals("one_piece", TryOnClient.roleFor("D"));
        assertEquals("one_piece", TryOnClient.roleFor("Q"));
        assertEquals("outerwear", TryOnClient.roleFor("O"));
        assertEquals("shoes", TryOnClient.roleFor("S"));
        assertEquals("bag", TryOnClient.roleFor("G"));
        for (String category : new String[]{"H", "Y", "J", "R", "F", "K", "P", "X"}) {
            assertEquals("accessory", TryOnClient.roleFor(category));
        }
        assertEquals("", TryOnClient.roleFor("W"));
        assertEquals("day", TryOnClient.SCENE_TIME_DAY);
        assertEquals("sunset_twilight", TryOnClient.SCENE_TIME_EVENING);
        if (!TryOnClient.isSceneTime("day") || !TryOnClient.isSceneTime("sunset_twilight")) {
            throw new AssertionError("day/evening scene-time values must match the Edge Function allowlist");
        }
        if (TryOnClient.isSceneTime("night") || TryOnClient.isSceneTime("")) {
            throw new AssertionError("unsupported scene-time values must be rejected");
        }
        if (!TryOnConfig.FEATURE_ENABLED) throw new AssertionError("native try-on client gate must be enabled for the allowlisted rollout");
        if (TryOnConfig.MAX_ITEMS != 15) throw new AssertionError("server/client max-item contract changed");
        if (TryOnConfig.MAX_PERSON_BYTES != 1_500_000 || TryOnConfig.MAX_ITEM_BYTES != 450_000) {
            throw new AssertionError("compressed image budgets differ from the web client/server contract");
        }
        System.out.println("native try-on offline contract passed (category roles, day/evening allowlist, image limits, enabled client gate with server-enforced access)");
    }

    private static void assertEquals(String expected, String actual) {
        if (!expected.equals(actual)) throw new AssertionError("expected " + expected + ", got " + actual);
    }
}
