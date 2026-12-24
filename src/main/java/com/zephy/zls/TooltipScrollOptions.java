package com.zephy.zls;

public class TooltipScrollOptions {
    private static boolean isItemEnabled = true;
    private static boolean isChatEnabled = true;

    public static void SetIsItemEnabled(boolean _isItemEnabled) {
        isItemEnabled = _isItemEnabled;
    }
    public static boolean GetIsItemEnabled() {
        return isItemEnabled;
    }

    public static void SetIsChatEnabled(boolean _isChatEnabled) {
        isChatEnabled = _isChatEnabled;
    }
    public static boolean GetIsChatEnabled() {
        return isChatEnabled;
    }
}
