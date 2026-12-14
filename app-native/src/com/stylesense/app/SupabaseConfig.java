package com.stylesense.app;

/** Public Supabase client settings shared with the StyleSense website. */
final class SupabaseConfig {
    static final String URL = "https://sckvvierunssukuhmivv.supabase.co";
    static final String PUBLISHABLE_KEY = "sb_publishable_3cJQ-Pi_B5Pq9cA0QMEFUA_rHNlUzEb";
    static final String WEBSITE_AUTH_REDIRECT = "https://stylesense-eight.vercel.app/";
    static final String TRYON_FUNCTION = URL + "/functions/v1/tryon-gpt-image";
    static final String TURNSTILE_SITE_KEY = "0x4AAAAAAGsaoEyMIMyKOv8Z";
    static final String TURNSTILE_BASE_URL = "https://stylesense-eight.vercel.app/";

    private SupabaseConfig() {}
}
