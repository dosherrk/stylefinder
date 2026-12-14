package com.stylesense.app;

/** Regression test for bottom-navigation tab range, including the profile destination. */
public final class TabRoutingTest {
    public static void main(String[] args) {
        for (int tab = MainActivity.TAB_PHOTO; tab < MainActivity.TAB_COUNT; tab++) {
            if (!MainActivity.isValidTab(tab)) {
                throw new AssertionError("valid navigation destination was rejected: " + tab);
            }
        }
        if (!MainActivity.isValidTab(MainActivity.TAB_PROFILE)) {
            throw new AssertionError("profile destination must be reachable");
        }
        if (MainActivity.isValidTab(MainActivity.TAB_PHOTO - 1)
                || MainActivity.isValidTab(MainActivity.TAB_COUNT)) {
            throw new AssertionError("invalid navigation destination was accepted");
        }
        System.out.println("TabRoutingTest: all five navigation tabs, including Profile, are reachable");
    }
}
