package com.example.hellokebbi;

import androidx.appcompat.app.AppCompatActivity;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.Toast;

import com.nuwarobotics.service.IClientId;
import com.nuwarobotics.service.agent.NuwaRobotAPI;
import com.nuwarobotics.service.agent.RobotEventListener;

public class MainActivity extends AppCompatActivity {

    private NuwaRobotAPI mRobot;
    private Button leftHandButton;
    private Button bothHandsButton;
    private Button rightHandButton;
    private Button openAIButton;
    private Button realtimeButton;
    private boolean isSDKReady = false;
    private String currentlyPlayingMotion = null;
    
    // Motion names for the three gestures
    private static final String LEFT_HAND_MOTION = "888_ML_Lhandshake_08"; // Left handshake motion
    private static final String BOTH_HANDS_MOTION = "666_RE_Bye"; // Goodbye wave motion
    private static final String RIGHT_HAND_MOTION = "666_RE_Hello"; // Hello wave motion

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // Initialize views
        leftHandButton = findViewById(R.id.leftHandButton);
        bothHandsButton = findViewById(R.id.bothHandsButton);
        rightHandButton = findViewById(R.id.rightHandButton);
        openAIButton = findViewById(R.id.openAIButton);
        realtimeButton = findViewById(R.id.realtimeButton);

        // Initialize Nuwa Robot API
        try {
            String your_app_package_name = getPackageName();
            IClientId id = new IClientId(your_app_package_name);
            mRobot = new NuwaRobotAPI(this, id);

            // Register robot event listener
            mRobot.registerRobotEventListener(new RobotEventListener() {
                @Override
                public void onWikiServiceStart() {
                    // SDK is ready
                    isSDKReady = true;
                    runOnUiThread(() -> {
                        Toast.makeText(MainActivity.this, "Nuwa SDK Ready!", Toast.LENGTH_SHORT).show();
                        enableGestureButtons(true);

                        // Test Java 11 features
                        testJava11Features();
                    });
                }

                @Override
                public void onWikiServiceStop() {
                    isSDKReady = false;
                }

                @Override
                public void onWikiServiceCrash() {
                    isSDKReady = false;
                }

                @Override
                public void onWikiServiceRecovery() {}

                @Override
                public void onStartOfMotionPlay(String motion) {
                    android.util.Log.d("MainActivity", "Motion started: " + motion);
                    runOnUiThread(() -> {
                        Toast.makeText(MainActivity.this, "Started: " + motion, Toast.LENGTH_SHORT).show();
                    });
                }

                @Override
                public void onPauseOfMotionPlay(String motion) {}

                @Override
                public void onStopOfMotionPlay(String motion) {}

                @Override
                public void onCompleteOfMotionPlay(String motion) {
                    android.util.Log.d("MainActivity", "Motion completed: " + motion);
                    runOnUiThread(() -> {
                        Toast.makeText(MainActivity.this, "Completed: " + motion, Toast.LENGTH_SHORT).show();
                        currentlyPlayingMotion = null;
                        enableGestureButtons(true);
                    });

                    // Hide window after motion completes (required when autoFadeIn is true)
                    if (mRobot != null) {
                        mRobot.hideWindow(true);
                    }
                }

                @Override
                public void onPlayBackOfMotionPlay(String motion) {}

                @Override
                public void onErrorOfMotionPlay(int errorCode) {
                    android.util.Log.e("MainActivity", "Motion error code: " + errorCode);
                    runOnUiThread(() -> {
                        String errorMsg = "Motion Error: " + errorCode;
                        switch (errorCode) {
                            case 1:
                                errorMsg += " (File not found)";
                                android.util.Log.e("MainActivity", "Motion file not found!");
                                break;
                            case 2:
                                errorMsg += " (Motion playing)";
                                break;
                            case 3:
                                errorMsg += " (System error)";
                                break;
                            case 9999:
                                errorMsg += " (Unknown error - check motion format)";
                                android.util.Log.e("MainActivity", "Error 9999 - motion format may be incorrect");
                                break;
                            default:
                                errorMsg += " (Undocumented error)";
                                break;
                        }

                        Toast.makeText(MainActivity.this, errorMsg, Toast.LENGTH_LONG).show();

                        // Reset state on error
                        currentlyPlayingMotion = null;
                        enableGestureButtons(true);
                    });

                    // Hide window on error (required when autoFadeIn is true)
                    if (mRobot != null) {
                        mRobot.hideWindow(true);
                    }
                }

                @Override
                public void onPrepareMotion(boolean isPrepared, String motion, float duration) {
                    if (isPrepared) {
                        runOnUiThread(() -> {
                            Toast.makeText(MainActivity.this,
                                "Motion ready: " + motion + " (" + duration + "s)",
                                Toast.LENGTH_SHORT).show();
                        });
                    }
                }

                @Override
                public void onTouchEvent(int type, int x) {}

                @Override
                public void onMotorErrorEvent(int motorNumber, int errorType) {}

                @Override
                public void onDropSensorEvent(int status) {}

                @Override
                public void onActionEvent(int event, int status) {}

                @Override
                public void onFaceSpeaker(float direction) {}

                @Override
                public void onRawTouch(int type, int x, int y) {}

                @Override
                public void onTouchEyes(int type, int touches) {}

                @Override
                public void onWindowSurfaceReady() {}

                @Override
                public void onWindowSurfaceDestroy() {}

                @Override
                public void onLongPress(int type) {}

                @Override
                public void onTap(int type) {}

                @Override
                public void onPIREvent(int event) {}

                @Override
                public void onGetCameraPose(float v1, float v2, float v3, float v4, float v5, float v6,
                                           float v7, float v8, float v9, float v10, float v11, float v12) {}

                @Override
                public void onCameraOfMotionPlay(String motion) {}
            });

            // Disable system LED for app control
            if (mRobot != null) {
                mRobot.disableSystemLED();
            }

        } catch (Exception e) {
            Toast.makeText(this, "Failed to initialize Nuwa SDK: " + e.getMessage(),
                         Toast.LENGTH_LONG).show();
        }

        // Set up gesture buttons
        setupGestureButtons();

        // Set up OpenAI button
        openAIButton.setOnClickListener(v -> {
            Intent intent = new Intent(MainActivity.this, OpenAIActivity.class);
            startActivity(intent);
        });
        
        // Set up Realtime button
        realtimeButton.setOnClickListener(v -> {
            Intent intent = new Intent(MainActivity.this, RealtimeActivity.class);
            startActivity(intent);
        });
    }

    /**
     * Set up the three gesture buttons
     */
    private void setupGestureButtons() {
        // Initially disable buttons until SDK is ready
        enableGestureButtons(false);

        // Left hand button
        leftHandButton.setOnClickListener(v -> {
            playMotion(LEFT_HAND_MOTION, "Left Hand");
        });

        // Both hands button
        bothHandsButton.setOnClickListener(v -> {
            playMotion(BOTH_HANDS_MOTION, "Both Hands");
        });

        // Right hand button
        rightHandButton.setOnClickListener(v -> {
            playMotion(RIGHT_HAND_MOTION, "Right Hand");
        });
    }

    /**
     * Play a motion with the given name
     */
    private void playMotion(String motionName, String description) {
        if (!isRobotReady()) {
            Toast.makeText(this, "Robot not ready", Toast.LENGTH_SHORT).show();
            return;
        }

        try {
            // Stop any currently playing motion
            if (currentlyPlayingMotion != null) {
                mRobot.motionStop(true);
                Thread.sleep(100); // Small delay to ensure stop completes
            }

            // Play the new motion
            mRobot.motionPlay(motionName, true);
            currentlyPlayingMotion = motionName;

            // Disable buttons while playing
            enableGestureButtons(false);

            Toast.makeText(this, "Playing: " + description, Toast.LENGTH_SHORT).show();
            android.util.Log.d("MainActivity", "Playing motion: " + motionName);

        } catch (Exception e) {
            Toast.makeText(this, "Error playing motion: " + e.getMessage(), Toast.LENGTH_LONG).show();
            android.util.Log.e("MainActivity", "Error playing motion", e);
            currentlyPlayingMotion = null;
            enableGestureButtons(true);
        }
    }

    /**
     * Stop the currently playing motion
     */
    private void stopMotion() {
        if (mRobot != null && mRobot.isKiWiServiceReady()) {
            try {
                mRobot.motionStop(true);
                currentlyPlayingMotion = null;
                enableGestureButtons(true);
                Toast.makeText(this, "Motion stopped", Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(this, "Error stopping motion: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }
    }

    /**
     * Enable or disable gesture buttons
     */
    private void enableGestureButtons(boolean enabled) {
        leftHandButton.setEnabled(enabled && isSDKReady);
        bothHandsButton.setEnabled(enabled && isSDKReady);
        rightHandButton.setEnabled(enabled && isSDKReady);
    }

    @Override
    protected void onPause() {
        super.onPause();
        // Enable system LED when app is paused
        if (mRobot != null) {
            try {
                mRobot.enableSystemLED();
            } catch (Exception e) {
                // Handle error
            }
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // Stop all motions before releasing
        stopMotion();

        // Release robot resources
        if (mRobot != null) {
            try {
                mRobot.release();
            } catch (Exception e) {
                // Handle error
            }
        }
    }

    /**
     * Helper method to check if SDK is ready
     */
    private boolean isRobotReady() {
        return mRobot != null && mRobot.isKiWiServiceReady();
    }

    /**
     * Test Java 11 features to verify compatibility
     */
    private void testJava11Features() {
        try {
            // Test 1: var keyword (Java 10+)
            var testString = "Java 11 is working!";

            // Test 2: String methods from Java 11
            String multiline = "  Test  ";
            String stripped = multiline.strip(); // Java 11 method
            boolean isBlankTest = "   ".isBlank(); // Java 11 method

            // Test 3: List.of() (Java 9+)
            var list = java.util.List.of("Hello", "Java", "11");

            // Test 4: String repeat (Java 11)
            String repeated = "Java".repeat(3);

            // Show success message
            String message = "✅ Java 11 Test Success!\n" +
                           "- var keyword: ✓\n" +
                           "- String.strip(): ✓\n" +
                           "- String.isBlank(): ✓\n" +
                           "- List.of(): ✓\n" +
                           "- String.repeat(): ✓\n" +
                           "Result: " + repeated;

            android.util.Log.d("MainActivity", message);
            Toast.makeText(this, "Java 11 features verified! ✅", Toast.LENGTH_LONG).show();

        } catch (Exception e) {
            String errorMsg = "❌ Java 11 test failed: " + e.getMessage();
            android.util.Log.e("MainActivity", errorMsg, e);
            Toast.makeText(this, errorMsg, Toast.LENGTH_LONG).show();
        }
    }
}
