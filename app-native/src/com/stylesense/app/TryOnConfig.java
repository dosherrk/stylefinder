package com.stylesense.app;

/** Client-side release gate for the native try-on flow. Keep false until production rollout. */
final class TryOnConfig {
    static final boolean FEATURE_ENABLED = false;
    static final int MAX_ITEMS = 15;
    static final int MAX_REQUEST_BYTES = 12 * 1024 * 1024;
    static final int MAX_PERSON_BYTES = 1_500_000;
    static final int MAX_ITEM_BYTES = 450_000;

    private TryOnConfig() {}
}
