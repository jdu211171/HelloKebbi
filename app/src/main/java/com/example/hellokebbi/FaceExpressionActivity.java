package com.example.hellokebbi;

import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.GridLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.nuwarobotics.service.IClientId;
import com.nuwarobotics.service.agent.NuwaRobotAPI;
import com.nuwarobotics.service.agent.RobotEventListener;

/**
 * Activity for testing and demonstrating face expressions
 */
public class FaceExpressionActivity extends AppCompatActivity {
    
    private NuwaRobotAPI mRobot;
    private FaceExpressionManager faceManager;
    private TextView statusText;
    private GridLayout expressionGrid;
    private Button stopAllButton;
    private Button sequenceButton;
    
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_face_expression);
        
        // Enable back button in action bar
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setDisplayShowHomeEnabled(true);
            getSupportActionBar().setTitle("Face Expressions");
        }
        
        // Initialize views
        statusText = findViewById(R.id.statusText);
        expressionGrid = findViewById(R.id.expressionGrid);
        stopAllButton = findViewById(R.id.stopAllButton);
        sequenceButton = findViewById(R.id.sequenceButton);
        
        // Initialize robot
        initializeRobot();
        
        // Set up stop button
        stopAllButton.setOnClickListener(v -> {
            if (faceManager != null) {
                faceManager.stopAllExpressions();
                statusText.setText("All expressions stopped");
            }
        });
        
        // Set up sequence demo button
        sequenceButton.setOnClickListener(v -> demonstrateSequence());
        
        // Initially disable buttons until robot is ready
        setButtonsEnabled(false);
    }
    
    private void initializeRobot() {
        try {
            String packageName = getPackageName();
            IClientId clientId = new IClientId(packageName);
            mRobot = new NuwaRobotAPI(this, clientId);
            
            // Register robot event listener
            mRobot.registerRobotEventListener(new RobotEventListener() {
                @Override
                public void onWikiServiceStart() {
                    runOnUiThread(() -> {
                        statusText.setText("Robot ready for face expressions!");
                        
                        // Initialize face manager
                        faceManager = new FaceExpressionManager(FaceExpressionActivity.this, mRobot);
                        
                        // Set up expression buttons
                        setupExpressionButtons();
                        setButtonsEnabled(true);
                        
                        // Face is ready to use
                        if (mRobot != null && mRobot.isKiWiServiceReady()) {
                            // Face control is automatically available when SDK is ready
                        }
                    });
                }
                
                @Override
                public void onWikiServiceStop() {
                    runOnUiThread(() -> {
                        statusText.setText("Robot service stopped");
                        setButtonsEnabled(false);
                    });
                }
                
                @Override
                public void onWikiServiceCrash() {
                    runOnUiThread(() -> {
                        statusText.setText("Robot service crashed");
                        setButtonsEnabled(false);
                    });
                }
                
                @Override
                public void onTouchEyes(int type, int touches) {
                    runOnUiThread(() -> {
                        String touchType = type == 0 ? "Left eye" : "Right eye";
                        statusText.setText(touchType + " touched!");
                        
                        // Show different expression based on which eye is touched
                        if (faceManager != null) {
                            faceManager.showExpression(type == 0 ? "shy" : "happy");
                        }
                    });
                }
                
                @Override
                public void onWindowSurfaceReady() {
                    runOnUiThread(() -> statusText.setText("Face display ready"));
                }
                
                @Override
                public void onWindowSurfaceDestroy() {
                    runOnUiThread(() -> statusText.setText("Face display destroyed"));
                }
                
                // Implement other required methods with empty bodies
                @Override
                public void onWikiServiceRecovery() {}
                @Override
                public void onStartOfMotionPlay(String motion) {
                    runOnUiThread(() -> statusText.setText("Playing: " + motion));
                }
                @Override
                public void onPauseOfMotionPlay(String motion) {}
                @Override
                public void onStopOfMotionPlay(String motion) {}
                @Override
                public void onCompleteOfMotionPlay(String motion) {
                    runOnUiThread(() -> statusText.setText("Completed: " + motion));
                }
                @Override
                public void onPlayBackOfMotionPlay(String motion) {}
                @Override
                public void onErrorOfMotionPlay(int errorCode) {
                    runOnUiThread(() -> statusText.setText("Motion error: " + errorCode));
                }
                @Override
                public void onPrepareMotion(boolean isPrepared, String motion, float duration) {}
                @Override
                public void onTouchEvent(int type, int x) {}
                @Override
                public void onMotorErrorEvent(int motorNumber, int errorType) {}
                @Override
                public void onDropSensorEvent(int status) {}
                @Override
                public void onActionEvent(int event, int status) {}
                @Override
                public void onFaceSpeaker(float direction) {
                    runOnUiThread(() -> {
                        statusText.setText("Face speaker direction: " + direction);
                        // Turn face towards speaker
                        if (faceManager != null && Math.abs(direction) > 30) {
                            faceManager.showExpression("think");
                        }
                    });
                }
                @Override
                public void onRawTouch(int type, int x, int y) {}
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
            Toast.makeText(this, "Failed to initialize robot: " + e.getMessage(), 
                         Toast.LENGTH_LONG).show();
        }
    }
    
    private void setupExpressionButtons() {
        if (faceManager == null) return;
        
        // Define expressions to show
        String[][] expressions = {
            {"happy", "😊 Happy"},
            {"very_happy", "😄 Very Happy"},
            {"laugh", "😂 Laugh"},
            {"sad", "😢 Sad"},
            {"very_sad", "😭 Very Sad"},
            {"shy", "😳 Shy"},
            {"shy_hide", "🙈 Shy Hide"},
            {"hide", "🫣 Hide"},
            {"think", "🤔 Think"},
            {"surprised", "😮 Surprised"},
            {"angry", "😠 Angry"},
            {"grimace", "😬 Grimace"},
            {"shrink", "😖 Shrink"},
            {"fear", "😨 Fear"},
            {"disdain", "😒 Disdain"},
            {"show_face", "👤 Show Face"},
            {"hide_face", "🚫 Hide Face"}
        };
        
        // Clear existing buttons
        expressionGrid.removeAllViews();
        
        // Create buttons for each expression
        for (String[] expr : expressions) {
            Button button = new Button(this);
            button.setText(expr[1]);
            button.setOnClickListener(v -> {
                if (faceManager != null) {
                    statusText.setText("Showing: " + expr[1]);
                    faceManager.showExpression(expr[0]);
                    
                    // Also use TTS for some expressions
                    if (mRobot != null && mRobot.isKiWiServiceReady()) {
                        String speech = getSpeechForExpression(expr[0]);
                        if (speech != null) {
                            mRobot.startTTS(speech);
                        }
                    }
                }
            });
            
            // Set button layout params
            GridLayout.LayoutParams params = new GridLayout.LayoutParams();
            params.width = 0;
            params.height = GridLayout.LayoutParams.WRAP_CONTENT;
            params.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            params.setMargins(8, 8, 8, 8);
            button.setLayoutParams(params);
            
            expressionGrid.addView(button);
        }
    }
    
    private String getSpeechForExpression(String expression) {
        switch (expression) {
            case "happy":
                return "I'm feeling happy!";
            case "very_happy":
                return "I'm so happy I could dance!";
            case "laugh":
                return "Ha ha ha ha!";
            case "sad":
                return "I'm feeling a bit sad...";
            case "very_sad":
                return "Oh no, I'm really sad now...";
            case "shy":
                return "Oh, I'm feeling shy...";
            case "think":
                return "Let me think about that...";
            case "surprised":
                return "Wow! I'm surprised!";
            case "angry":
                return "I'm getting angry!";
            case "fear":
                return "Oh no, I'm scared!";
            default:
                return null;
        }
    }
    
    private void demonstrateSequence() {
        if (faceManager == null) return;
        
        statusText.setText("Playing emotion sequence...");
        setButtonsEnabled(false);
        
        // Demo sequence showing emotional journey
        String[] sequence = {
            "happy",
            "surprised",
            "think",
            "very_happy",
            "shy",
            "hide",
            "show_face",
            "happy"
        };
        
        faceManager.showExpressionSequence(sequence, 2000);
        
        // Re-enable buttons after sequence
        new android.os.Handler().postDelayed(() -> {
            setButtonsEnabled(true);
            statusText.setText("Sequence complete!");
        }, sequence.length * 2000 + 2000);
    }
    
    private void setButtonsEnabled(boolean enabled) {
        stopAllButton.setEnabled(enabled);
        sequenceButton.setEnabled(enabled);
        
        for (int i = 0; i < expressionGrid.getChildCount(); i++) {
            View child = expressionGrid.getChildAt(i);
            if (child instanceof Button) {
                child.setEnabled(enabled);
            }
        }
    }
    
    @Override
    protected void onPause() {
        super.onPause();
        // Stop expressions and enable system LED
        if (faceManager != null) {
            faceManager.stopAllExpressions();
        }
        if (mRobot != null) {
            try {
                mRobot.enableSystemLED();
            } catch (Exception e) {
                // Handle error
            }
        }
    }
    
    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        // Handle action bar back button
        if (item.getItemId() == android.R.id.home) {
            onBackPressed();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
    
    @Override
    protected void onDestroy() {
        super.onDestroy();
        
        // Clean up
        if (faceManager != null) {
            faceManager.stopAllExpressions();
        }
        
        if (mRobot != null) {
            try {
                mRobot.release();
            } catch (Exception e) {
                // Handle error
            }
        }
    }
}