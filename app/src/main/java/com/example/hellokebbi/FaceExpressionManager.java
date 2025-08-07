package com.example.hellokebbi;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.nuwarobotics.service.agent.NuwaRobotAPI;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Manager class for handling Kebbi robot face expressions
 * Combines face display control, LED patterns, and facial animations
 */
public class FaceExpressionManager {
    private static final String TAG = "FaceExpressionManager";
    
    private final NuwaRobotAPI robotAPI;
    private final Context context;
    private final Handler mainHandler;
    private final LinkedBlockingQueue<Expression> expressionQueue;
    private boolean isProcessing = false;
    
    // Face expression to motion mapping
    private final Map<String, FaceExpression> faceExpressions = new HashMap<>();
    
    // LED patterns for expressions
    private final Map<String, LEDPattern> ledPatterns = new HashMap<>();
    
    /**
     * Face expression data class
     */
    public static class FaceExpression {
        public final String motionName;
        public final boolean showWindow;
        public final int duration; // milliseconds
        public final boolean autoHide;
        
        public FaceExpression(String motionName, boolean showWindow, int duration, boolean autoHide) {
            this.motionName = motionName;
            this.showWindow = showWindow;
            this.duration = duration;
            this.autoHide = autoHide;
        }
    }
    
    /**
     * LED pattern data class
     */
    public static class LEDPattern {
        public final int color;
        public final int blinkCount;
        public final int blinkDuration;
        
        public LEDPattern(int color, int blinkCount, int blinkDuration) {
            this.color = color;
            this.blinkCount = blinkCount;
            this.blinkDuration = blinkDuration;
        }
    }
    
    /**
     * Expression queue item
     */
    private static class Expression {
        public final String name;
        public final Runnable onComplete;
        
        public Expression(String name, Runnable onComplete) {
            this.name = name;
            this.onComplete = onComplete;
        }
    }
    
    public FaceExpressionManager(Context context, NuwaRobotAPI robotAPI) {
        this.context = context;
        this.robotAPI = robotAPI;
        this.mainHandler = new Handler(Looper.getMainLooper());
        this.expressionQueue = new LinkedBlockingQueue<>();
        
        initializeFaceExpressions();
        initializeLEDPatterns();
        startExpressionProcessor();
    }
    
    private void initializeFaceExpressions() {
        // Happy expressions
        faceExpressions.put("happy", new FaceExpression("000_P5_HeadHappy01", true, 5000, false));
        faceExpressions.put("very_happy", new FaceExpression("000_P5_HeadHappy02", true, 5000, false));
        faceExpressions.put("laugh", new FaceExpression("666_PE_OperaFace", true, 5000, false));
        
        // Sad expressions
        faceExpressions.put("sad", new FaceExpression("001_S2_Sad", true, 5000, false));
        faceExpressions.put("very_sad", new FaceExpression("000_P5_HeadSad_A", true, 5000, false));
        
        // Shy expressions
        faceExpressions.put("shy", new FaceExpression("000_P5_HeadShy_A", true, 5000, false));
        faceExpressions.put("shy_hide", new FaceExpression("000_P5_HeadShy_B", true, 5000, false));
        
        // Other expressions
        faceExpressions.put("hide", new FaceExpression("000_P5_HeadHide_A", true, 3000, true));
        faceExpressions.put("think", new FaceExpression("666_BA_TurnHead", true, 5000, false));
        faceExpressions.put("surprised", new FaceExpression("666_SA_Shocked", true, 5000, false));
        faceExpressions.put("angry", new FaceExpression("000_J3_MonkeyYellS", true, 5000, false));
        faceExpressions.put("grimace", new FaceExpression("001_J1_Grimace", true, 5000, false));
        
        // Face-specific animations from motion list
        faceExpressions.put("shrink", new FaceExpression("666_PE_Shrink", true, 5000, false));
        faceExpressions.put("fear", new FaceExpression("666_EM_Fear01", true, 5000, false));
        faceExpressions.put("disdain", new FaceExpression("666_EM_Disdain", true, 5000, false));
        faceExpressions.put("curse", new FaceExpression("666_EM_Curse", true, 5000, false));
        
        // Window control expressions
        faceExpressions.put("show_face", new FaceExpression(null, true, 0, false));
        faceExpressions.put("hide_face", new FaceExpression(null, false, 0, true));
    }
    
    private void initializeLEDPatterns() {
        // LED patterns for different emotions
        ledPatterns.put("happy", new LEDPattern(0x00FF00, 3, 200)); // Green blinks
        ledPatterns.put("sad", new LEDPattern(0x0000FF, 0, 0)); // Steady blue
        ledPatterns.put("angry", new LEDPattern(0xFF0000, 5, 150)); // Fast red blinks
        ledPatterns.put("surprised", new LEDPattern(0xFFFF00, 2, 500)); // Yellow blinks
        ledPatterns.put("thinking", new LEDPattern(0x00FFFF, 0, 0)); // Steady cyan
    }
    
    /**
     * Show a face expression
     */
    public void showExpression(String expressionName) {
        showExpression(expressionName, null);
    }
    
    /**
     * Show a face expression with completion callback
     */
    public void showExpression(String expressionName, Runnable onComplete) {
        try {
            expressionQueue.put(new Expression(expressionName, onComplete));
        } catch (InterruptedException e) {
            Log.e(TAG, "Failed to queue expression", e);
        }
    }
    
    /**
     * Process expressions from the queue
     */
    private void startExpressionProcessor() {
        new Thread(() -> {
            while (true) {
                try {
                    Expression expression = expressionQueue.take();
                    isProcessing = true;
                    processExpression(expression);
                    isProcessing = false;
                } catch (InterruptedException e) {
                    Log.e(TAG, "Expression processor interrupted", e);
                    break;
                }
            }
        }).start();
    }
    
    private void processExpression(Expression expression) {
        FaceExpression faceExp = faceExpressions.get(expression.name);
        if (faceExp == null) {
            Log.w(TAG, "Unknown expression: " + expression.name);
            if (expression.onComplete != null) {
                mainHandler.post(expression.onComplete);
            }
            return;
        }
        
        // Apply LED pattern if available
        LEDPattern ledPattern = ledPatterns.get(expression.name);
        if (ledPattern != null && robotAPI != null) {
            applyLEDPattern(ledPattern);
        }
        
        // Show/hide window as needed
        if (robotAPI != null && robotAPI.isKiWiServiceReady()) {
            try {
                if (faceExp.showWindow) {
                    // Show window on robot face
                    robotAPI.showWindow(true); // true = show on robot face
                } else if (expression.name.equals("hide_face")) {
                    robotAPI.hideWindow(true);
                }
                
                // Play motion if specified
                if (faceExp.motionName != null) {
                    robotAPI.motionPlay(faceExp.motionName, true);
                    Log.d(TAG, "Playing face expression: " + expression.name + " -> " + faceExp.motionName);
                }
                
                // Wait for duration
                if (faceExp.duration > 0) {
                    Thread.sleep(faceExp.duration);
                }
                
                // Auto hide if needed (commented out to keep face visible)
                // if (faceExp.autoHide) {
                //     robotAPI.hideWindow(true);
                // }
                
            } catch (Exception e) {
                Log.e(TAG, "Error showing expression", e);
            }
        }
        
        // Run completion callback
        if (expression.onComplete != null) {
            mainHandler.post(expression.onComplete);
        }
    }
    
    /**
     * Apply LED pattern for expression
     */
    private void applyLEDPattern(LEDPattern pattern) {
        // Note: The SDK doesn't provide direct LED color control
        // This is a placeholder for future implementation
        // You might need to use system commands or additional APIs
        Log.d(TAG, "LED pattern: color=" + pattern.color + ", blinks=" + pattern.blinkCount);
    }
    
    /**
     * Show multiple expressions in sequence
     */
    public void showExpressionSequence(String[] expressions, long delayBetween) {
        new Thread(() -> {
            for (String expression : expressions) {
                showExpression(expression);
                try {
                    Thread.sleep(delayBetween);
                } catch (InterruptedException e) {
                    break;
                }
            }
        }).start();
    }
    
    /**
     * Show face with custom content
     */
    public void showCustomFace() {
        if (robotAPI != null && robotAPI.isKiWiServiceReady()) {
            try {
                // Show window on face
                robotAPI.showWindow(true);
                Log.d(TAG, "Showing custom face window");
            } catch (Exception e) {
                Log.e(TAG, "Error showing custom face", e);
            }
        }
    }
    
    /**
     * Hide face display
     */
    public void hideFace() {
        if (robotAPI != null && robotAPI.isKiWiServiceReady()) {
            try {
                robotAPI.hideWindow(true);
                Log.d(TAG, "Hiding face window");
            } catch (Exception e) {
                Log.e(TAG, "Error hiding face", e);
            }
        }
    }
    
    /**
     * Stop all expressions and clear queue
     */
    public void stopAllExpressions() {
        expressionQueue.clear();
        hideFace();
    }
    
    /**
     * Check if an expression is currently being processed
     */
    public boolean isProcessing() {
        return isProcessing;
    }
    
    /**
     * Get available expression names
     */
    public String[] getAvailableExpressions() {
        return faceExpressions.keySet().toArray(new String[0]);
    }
}