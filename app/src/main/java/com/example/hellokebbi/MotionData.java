package com.example.hellokebbi;

/**
 * MotionData class containing predefined Kebbi robot motion names
 * Reference: https://developer-docs.nuwarobotics.com/sdk/kebbi_motion_preview/showPic.html
 */
public class MotionData {
    
    // Default motions when robot motion list can't be loaded
    // Using known working motion from SDK example
    public static final String[] MOTION_LIST = {
        //"987_EN_HappyBirthdayWaltz" // Known working motion from SDK example
    };
    
    // Motion descriptions for UI display
    public static final String[] MOTION_DESCRIPTIONS = {
        //"Happy Birthday Waltz"
    };
    
    /**
     * Get motion description by index
     * @param index Motion array index
     * @return Description string or motion name if out of bounds
     */
    public static String getMotionDescription(int index) {
        if (index >= 0 && index < MOTION_DESCRIPTIONS.length) {
            return MOTION_DESCRIPTIONS[index];
        }
        return MOTION_LIST[index];
    }
    
    /**
     * Get motion name by index
     * @param index Motion array index
     * @return Motion name or empty string if out of bounds
     */
    public static String getMotionName(int index) {
        if (index >= 0 && index < MOTION_LIST.length) {
            return MOTION_LIST[index];
        }
        return "";
    }
    
    /**
     * Get total number of available motions
     * @return Number of motions
     */
    public static int getMotionCount() {
        return MOTION_LIST.length;
    }
}