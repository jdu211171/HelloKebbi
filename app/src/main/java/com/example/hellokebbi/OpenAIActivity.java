package com.example.hellokebbi;

import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.nuwarobotics.service.IClientId;
import com.nuwarobotics.service.agent.NuwaRobotAPI;
import com.nuwarobotics.service.agent.RobotEventListener;
import com.nuwarobotics.service.agent.VoiceEventListener;

/**
 * Example activity showing OpenAI integration with Kebbi robot
 */
public class OpenAIActivity extends AppCompatActivity {
    
    private NuwaRobotAPI mRobot;
    private OpenAIRobotHelper openAIHelper;
    
    private EditText messageInput;
    private Button sendButton;
    private TextView responseText;
    private TextView statusText;
    
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_openai);
        
        // Enable back button in action bar
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setDisplayShowHomeEnabled(true);
            getSupportActionBar().setTitle("OpenAI Assistant");
        }
        
        // Initialize views
        messageInput = findViewById(R.id.messageInput);
        sendButton = findViewById(R.id.sendButton);
        responseText = findViewById(R.id.responseText);
        statusText = findViewById(R.id.statusText);
        
        // Initialize Nuwa Robot
        initializeRobot();
        
        // Set up send button
        sendButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sendMessageToAI();
            }
        });
        
        // Initially disable send button until robot is ready
        sendButton.setEnabled(false);
        statusText.setText("Initializing robot...");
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
                        // Robot is ready
                        statusText.setText("Robot ready! You can start chatting.");
                        sendButton.setEnabled(true);
                        
                        // Initialize OpenAI helper with context for face expressions
                        openAIHelper = new OpenAIRobotHelper(OpenAIActivity.this, BuildConfig.OPENAI_API_KEY, mRobot);
                        
                        // Test robot with greeting
                        if (mRobot != null && mRobot.isKiWiServiceReady()) {
                            mRobot.motionPlay("888_ML_Openarm_11", true); // Welcome gesture
                        }
                    });
                }
                
                @Override
                public void onWikiServiceStop() {
                    runOnUiThread(() -> {
                        statusText.setText("Robot service stopped");
                        sendButton.setEnabled(false);
                    });
                }
                
                @Override
                public void onWikiServiceCrash() {
                    runOnUiThread(() -> {
                        statusText.setText("Robot service crashed");
                        sendButton.setEnabled(false);
                    });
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
                    runOnUiThread(() -> statusText.setText("Motion complete"));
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
            Toast.makeText(this, "Failed to initialize robot: " + e.getMessage(), 
                         Toast.LENGTH_LONG).show();
        }
    }
    
    private void sendMessageToAI() {
        String message = messageInput.getText().toString().trim();
        
        if (message.isEmpty()) {
            Toast.makeText(this, "Please enter a message", Toast.LENGTH_SHORT).show();
            return;
        }
        
        if (openAIHelper == null) {
            Toast.makeText(this, "OpenAI not initialized", Toast.LENGTH_SHORT).show();
            return;
        }
        
        // Disable send button while processing
        sendButton.setEnabled(false);
        statusText.setText("Thinking...");
        responseText.setText("...");
        
        // Send message to OpenAI
        openAIHelper.sendMessageAndAnimate(message, new OpenAIRobotHelper.ResponseCallback() {
            @Override
            public void onResponse(String response) {
                runOnUiThread(() -> {
                    responseText.setText(response);
                    statusText.setText("Ready");
                    sendButton.setEnabled(true);
                    messageInput.setText("");
                    
                    // Also use TTS to speak the response
                    if (mRobot != null && mRobot.isKiWiServiceReady()) {
                        mRobot.startTTS(response);
                    }
                });
            }
            
            @Override
            public void onError(String error) {
                runOnUiThread(() -> {
                    responseText.setText("Error: " + error);
                    statusText.setText("Error occurred");
                    sendButton.setEnabled(true);
                    
                    // Play error motion
                    if (mRobot != null && mRobot.isKiWiServiceReady()) {
                        mRobot.motionPlay("888_ML_WOWBack_00", true);
                    }
                });
            }
        });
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
        
        // Clean up OpenAI helper
        if (openAIHelper != null) {
            openAIHelper.shutdown();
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
}