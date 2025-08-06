package com.example.hellokebbi;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import com.nuwarobotics.service.IClientId;
import com.nuwarobotics.service.agent.NuwaRobotAPI;
import com.nuwarobotics.service.agent.RobotEventListener;

public class MainActivity extends AppCompatActivity {

    private NuwaRobotAPI mRobot;
    private RecyclerView motionGrid;
    private MotionAdapter motionAdapter;
    private Button stopAllButton;
    private Button refreshButton;
    private Button openAIButton;
    private Button faceExpressionButton;
    private TextView motionCountText;
    private EditText searchMotions;
    private boolean isSDKReady = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // Initialize views
        motionGrid = findViewById(R.id.motionGrid);
        stopAllButton = findViewById(R.id.stopAllButton);
        refreshButton = findViewById(R.id.refreshButton);
        openAIButton = findViewById(R.id.openAIButton);
        faceExpressionButton = findViewById(R.id.faceExpressionButton);
        motionCountText = findViewById(R.id.motionCountText);
        searchMotions = findViewById(R.id.searchMotions);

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
                        setupMotionGrid();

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
                        if (motionAdapter != null) {
                            motionAdapter.onMotionComplete(motion);
                        }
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

                        // Show detailed error with last attempted motion
                        if (motionAdapter != null) {
                            String lastMotion = motionAdapter.getLastAttemptedMotion();
                            errorMsg += "\nMotion: " + lastMotion;
                        }

                        Toast.makeText(MainActivity.this, errorMsg, Toast.LENGTH_LONG).show();

                        // Reset adapter state on error
                        if (motionAdapter != null) {
                            motionAdapter.onMotionComplete("");
                        }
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

        // Set up UI even if SDK isn't ready yet
        setupMotionGrid();

        // Set up stop button
        stopAllButton.setOnClickListener(v -> {
            if (motionAdapter != null) {
                motionAdapter.stopAllMotions();
            }
        });

        // Set up refresh button
        refreshButton.setOnClickListener(v -> {
            Toast.makeText(this, "Refreshing motion list...", Toast.LENGTH_SHORT).show();
            loadRobotMotions();
        });

        // Set up OpenAI button
        openAIButton.setOnClickListener(v -> {
            Intent intent = new Intent(MainActivity.this, OpenAIActivity.class);
            startActivity(intent);
        });

        // Set up Face Expression button
        faceExpressionButton.setOnClickListener(v -> {
            Intent intent = new Intent(MainActivity.this, FaceExpressionActivity.class);
            startActivity(intent);
        });
    }

    /**
     * Set up the motion grid RecyclerView
     */
    private void setupMotionGrid() {
        // Set up GridLayoutManager with 2 columns for better readability
        GridLayoutManager layoutManager = new GridLayoutManager(this, 2);
        motionGrid.setLayoutManager(layoutManager);

        // Try to load real motion list from robot
        loadRobotMotions();
    }

    /**
     * Load actual motion list from robot
     */
    private void loadRobotMotions() {
        if (mRobot != null && mRobot.isKiWiServiceReady()) {
            try {
                // Get actual motion list from robot
                java.util.List<String> motionList = mRobot.getMotionList();

                if (motionList != null && !motionList.isEmpty()) {
                    android.util.Log.d("MainActivity", "Loaded " + motionList.size() + " motions from robot");

                    // Log all motion names for debugging
                    android.util.Log.d("MainActivity", "=== ALL MOTIONS ===");
                    for (int i = 0; i < motionList.size(); i++) {
                        android.util.Log.d("MainActivity", "Motion " + (i + 1) + ": " + motionList.get(i));
                    }
                    android.util.Log.d("MainActivity", "=== END MOTIONS ===");

                    // Update motion count display
                    motionCountText.setText("Total: " + motionList.size() + " motions");

                    // Create adapter with real motion list
                    motionAdapter = new MotionAdapter(this, mRobot, motionList);
                    motionGrid.setAdapter(motionAdapter);

                    // Setup search functionality
                    setupSearch(motionList);

                    Toast.makeText(this, "Loaded " + motionList.size() + " robot motions",
                                 Toast.LENGTH_SHORT).show();
                } else {
                    android.util.Log.w("MainActivity", "Motion list is empty, using default motions");
                    useDefaultMotions();
                }
            } catch (Exception e) {
                android.util.Log.e("MainActivity", "Error loading motion list", e);
                useDefaultMotions();
            }
        } else {
            android.util.Log.w("MainActivity", "Robot not ready, using default motions");
            useDefaultMotions();
        }
    }

    /**
     * Use default motions when robot motions can't be loaded
     */
    private void useDefaultMotions() {
        // Update motion count display
        motionCountText.setText("Using default motion (SDK not ready)");

        // Create adapter with default/test motions
        motionAdapter = new MotionAdapter(this, mRobot);
        motionGrid.setAdapter(motionAdapter);

        // Add item decoration for spacing (optional)
        motionGrid.setHasFixedSize(true);
    }

    /**
     * Setup search functionality for motion list
     */
    private void setupSearch(final java.util.List<String> allMotions) {
        searchMotions.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                String searchText = s.toString().toLowerCase().trim();

                if (searchText.isEmpty()) {
                    // Show all motions
                    motionAdapter = new MotionAdapter(MainActivity.this, mRobot, allMotions);
                    motionGrid.setAdapter(motionAdapter);
                    motionCountText.setText("Total: " + allMotions.size() + " motions");
                } else {
                    // Filter motions
                    java.util.List<String> filteredMotions = new java.util.ArrayList<>();
                    for (String motion : allMotions) {
                        if (motion.toLowerCase().contains(searchText)) {
                            filteredMotions.add(motion);
                        }
                    }

                    motionAdapter = new MotionAdapter(MainActivity.this, mRobot, filteredMotions);
                    motionGrid.setAdapter(motionAdapter);
                    motionCountText.setText("Showing: " + filteredMotions.size() + " of " + allMotions.size() + " motions");
                }
            }
        });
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
        if (motionAdapter != null) {
            motionAdapter.stopAllMotions();
        }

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
