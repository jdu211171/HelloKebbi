package com.example.hellokebbi;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.RemoteException;
import android.util.Log;

import com.nuwarobotics.service.agent.NuwaRobotAPI;
import com.nuwarobotics.service.facecontrol.IonCompleteListener;
import com.nuwarobotics.service.facecontrol.UnityFaceCallback;
import com.nuwarobotics.service.facecontrol.utils.ServiceConnectListener;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Manager class for handling Kebbi robot face expressions
 * Combines face display control, LED patterns, and facial animations
 */
public class FaceExpressionManager {
    private static final String TAG = "HelloKebbi";
    private final NuwaRobotAPI robotAPI;
    private final Context context;
    private final Handler mainHandler;
    private final LinkedBlockingQueue<Expression> expressionQueue;
    private boolean isProcessing = false;
    private volatile boolean faceVisible = false;
    private Runnable pendingShowRunnable = null;
    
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

        // Initialize Unity Face via NuwaRobotAPI (bind service and register callback)
        try {
            if (this.robotAPI != null) {
                this.robotAPI.initFaceControl(context, context.getClass().getName(), faceConnectListener);
            }
        } catch (Exception ignored) {}

        initializeFaceExpressions();
        initializeLEDPatterns();
        startExpressionProcessor();

        // Do not force-show face at init; will be shown on user action
    }
    
    private void initializeFaceExpressions() {
        // Limit to only three expressions
        // happy: use requested motion key (body motion that includes face)
        faceExpressions.put("happy", new FaceExpression("joyH_Cheer", false, 0, false));
        // think
        faceExpressions.put("think", new FaceExpression("666_SA_Think", false, 0, false));
        // sad
        faceExpressions.put("sad", new FaceExpression("666_EM_Sad02", false, 0, false));
    }
    
    private void initializeLEDPatterns() {
        // LED patterns for supported emotions only
        ledPatterns.put("happy", new LEDPattern(0x00FF00, 3, 200)); // Green blinks
        ledPatterns.put("sad", new LEDPattern(0x0000FF, 0, 0)); // Steady blue
        ledPatterns.put("think", new LEDPattern(0x00FFFF, 0, 0)); // Steady cyan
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
                    break;
                }
            }
        }).start();
    }
    
    private void processExpression(Expression expression) {
        Log.i(TAG, expression.name + " start");
        FaceExpression faceExp = faceExpressions.get(expression.name);
        if (faceExp == null) {
            // Unknown expression: keep face visible and ignore gracefully
            ensureFaceVisible();
            Log.i(TAG, expression.name + " ignored");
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
        
        // Execute using body motion API to ensure animation shows
        try {
            if (faceExp.showWindow && robotAPI != null) {
                ensureFaceVisible();
            }

            if (faceExp.motionName != null && robotAPI != null) {
                Log.i(TAG, faceExp.motionName + " start");
                robotAPI.motionPlay(faceExp.motionName, true);
                Log.i(TAG, faceExp.motionName + " success");
            }

            // If no motion key defined, honor duration as a simple delay
            if (faceExp.motionName == null && faceExp.duration > 0) {
                Thread.sleep(faceExp.duration);
            }

        } catch (Exception e) {
            Log.e(TAG, expression.name + " failure: " + e.getMessage());
        }
        
        // Run completion callback
        if (expression.onComplete != null) {
            mainHandler.post(expression.onComplete);
        }
        Log.i(TAG, expression.name + " success");
    }
    
    /**
     * Apply LED pattern for expression
     */
    private void applyLEDPattern(LEDPattern pattern) {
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
        ensureFaceVisible();
    }
    
    /**
     * Hide face display
     */
    public void hideFace() {
        try { if (robotAPI != null) { robotAPI.UnityFaceManager().hideUnity(); faceVisible = false; } } catch (Exception ignored) {}
    }

    // Speech-driven mouth control
    public void mouthOn(long speed) { try { if (robotAPI != null) robotAPI.UnityFaceManager().mouthOn(speed); } catch (Exception ignored) {} }
    public void mouthOff() { try { if (robotAPI != null) robotAPI.UnityFaceManager().mouthOff(); } catch (Exception ignored) {} }

    // Face control service connection and callback
    private final ServiceConnectListener faceConnectListener = new ServiceConnectListener() {
        @Override
        public void onConnectChanged(android.content.ComponentName componentName, boolean connected) {
            Log.i(TAG, "Face service connected=" + connected);
            try {
                if (connected && robotAPI != null) {
                    robotAPI.UnityFaceManager().registerCallback(unityCallback);
                }
            } catch (Exception ignored) {}
        }
    };

    private final UnityFaceCallback unityCallback = new UnityFaceCallback() {
        @Override public void on_touch_left_eye() { onFaceTapped(); }
        @Override public void on_touch_right_eye() { onFaceTapped(); }
        @Override public void on_touch_nose() { onFaceTapped(); }
        @Override public void on_touch_mouth() { onFaceTapped(); }
        @Override public void on_touch_head() { onFaceTapped(); }
        @Override public void on_touch_left_edge() { onFaceTapped(); }
        @Override public void on_touch_right_edge() { onFaceTapped(); }
        @Override public void on_touch_bottom() { onFaceTapped(); }
    };

    private void onFaceTapped() {
        // Show application UI for 5 seconds by hiding Unity face, then restore
        temporarilyShowAppFor(5000);
    }

    public void temporarilyShowAppFor(long durationMs) {
        mainHandler.post(() -> {
            try {
                if (robotAPI != null) {
                    robotAPI.UnityFaceManager().hideUnity();
                    faceVisible = false;
                }
            } catch (Exception ignored) {}

            if (pendingShowRunnable != null) {
                mainHandler.removeCallbacks(pendingShowRunnable);
            }
            pendingShowRunnable = () -> {
                try {
                    if (robotAPI != null) {
                        robotAPI.UnityFaceManager().showUnity();
                        faceVisible = true;
                    }
                } catch (Exception ignored) {}
            };
            mainHandler.postDelayed(pendingShowRunnable, Math.max(0, durationMs));
        });
    }

    private void ensureFaceVisible() {
        try {
            if (!faceVisible && robotAPI != null) {
                robotAPI.UnityFaceManager().showUnity();
                faceVisible = true;
            }
        } catch (Exception ignored) {}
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
