package com.example.hellokebbi;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;
import android.util.Log;
import com.nuwarobotics.service.facecontrol.UnityFaceManager;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.nuwarobotics.service.IClientId;
import com.nuwarobotics.service.agent.NuwaRobotAPI;
import com.nuwarobotics.service.agent.RobotEventListener;

public class MainActivity extends AppCompatActivity {
    private static final String TAG = "HelloKebbi";

    private NuwaRobotAPI mRobot;
    private RealtimeRobotHelper realtimeHelper;
    
    private EditText messageInput;
    private Button sendButton;
    private Button connectButton;
    private Button stopButton;
    private Button voiceButton;
    private TextView responseText;
    private TextView statusText;
    private TextView conversationText;
    
    private StringBuilder currentResponse = new StringBuilder();
    private static final int PERMISSION_REQUEST_RECORD_AUDIO = 1;
    private boolean isSDKReady = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // Initialize views
        messageInput = findViewById(R.id.messageInput);
        sendButton = findViewById(R.id.sendButton);
        responseText = findViewById(R.id.responseText);
        statusText = findViewById(R.id.statusText);
        connectButton = findViewById(R.id.connectButton);
        stopButton = findViewById(R.id.stopButton);
        voiceButton = findViewById(R.id.voiceButton);
        conversationText = findViewById(R.id.conversationText);
        
        // Set up connect button
        connectButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                connectButton.setEnabled(false);
                connectToRealtimeAPI();
            }
        });
        
        // Set up voice button
        voiceButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                voiceButton.setEnabled(false);
                voiceButton.postDelayed(() -> voiceButton.setEnabled(true), 500);
                toggleVoiceInput();
            }
        });

        // Set up stop conversation button
        stopButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                stopButton.setEnabled(false);
                if (realtimeHelper != null && realtimeHelper.isConnected()) {
                    realtimeHelper.stopConversation();
                }
                // Reset UI
                voiceButton.setText("🎤\nTap to Talk");
                voiceButton.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF4CAF50));
                statusText.setText("Stopped. Ready.");
                conversationText.setText("");
                stopButton.postDelayed(() -> stopButton.setEnabled(true), 600);
            }
        });
        
        // Set up send button
        sendButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sendMessageToRealtime();
            }
        });
        
        // Initially disable send and voice buttons until connected
        sendButton.setEnabled(false);
        voiceButton.setEnabled(false);
        stopButton.setEnabled(false);
        statusText.setText("Initializing robot...");
        
        // Request audio permission
        requestAudioPermission();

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
                        statusText.setText("Robot ready! Connect to Realtime API to start.");
                        connectButton.setEnabled(true);

                        // Initialize Realtime helper
                        realtimeHelper = new RealtimeRobotHelper(
                            MainActivity.this, 
                            BuildConfig.OPENAI_API_KEY, 
                            mRobot
                        );
                        // Do not show face until user clicks Connect/Mic
                    });
                }

                @Override
                public void onWikiServiceStop() {
                    isSDKReady = false;
                    runOnUiThread(() -> {
                        statusText.setText("Robot service stopped");
                        sendButton.setEnabled(false);
                    });
                }

                @Override
                public void onWikiServiceCrash() {
                    isSDKReady = false;
                    runOnUiThread(() -> {
                        statusText.setText("Robot service crashed");
                        sendButton.setEnabled(false);
                    });
                }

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
                    runOnUiThread(() -> statusText.setText("Motion complete: " + motion));
                    // Ensure system overlay face is hidden and Unity face is shown
                    try { if (mRobot != null) mRobot.hideWindow(true); } catch (Exception ignored) {}
                    try { UnityFaceManager.getInstance().showUnity(); } catch (Exception ignored) {}
                }

                @Override
                public void onPlayBackOfMotionPlay(String motion) {}

                @Override
                public void onErrorOfMotionPlay(int errorCode) {
                    runOnUiThread(() -> statusText.setText("Motion error: " + errorCode));
                    // Ensure system overlay face is hidden and Unity face is shown
                    try { if (mRobot != null) mRobot.hideWindow(true); } catch (Exception ignored) {}
                    try { UnityFaceManager.getInstance().showUnity(); } catch (Exception ignored) {}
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
                public void onWindowSurfaceDestroy() {
                    try { UnityFaceManager.getInstance().hideUnity(); } catch (Exception ignored) {}
                }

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
    }

    private void requestAudioPermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.RECORD_AUDIO},
                    PERMISSION_REQUEST_RECORD_AUDIO);
        }
    }
    
    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQUEST_RECORD_AUDIO) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(this, "Microphone permission granted", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "Microphone permission required for voice chat", Toast.LENGTH_LONG).show();
            }
        }
    }
    
    private void connectToRealtimeAPI() {
        if (realtimeHelper == null) {
            Toast.makeText(this, "Realtime helper not initialized", Toast.LENGTH_SHORT).show();
            return;
        }
        
        statusText.setText("Connecting to Realtime API...");
        connectButton.setEnabled(false);
        
        realtimeHelper.connect(new RealtimeRobotHelper.ConnectionCallback() {
            @Override
            public void onConnected() {
                runOnUiThread(() -> {
                    statusText.setText("Connected! Tap the microphone to speak.");
                    sendButton.setEnabled(true);
                    voiceButton.setEnabled(true);
                    stopButton.setEnabled(true);
                    connectButton.setText("Connected ✓");
                    connectButton.setEnabled(false);
                    conversationText.setText("Ready for conversation");
                    // Show face when user connects
                    try { UnityFaceManager.getInstance().showUnity(); } catch (Exception ignored) {}
                    
                    // Play connected gesture
                    if (mRobot != null && mRobot.isKiWiServiceReady()) {
                        // Motions disabled
                    }
                });
            }
            
            @Override
            public void onError(String error) {
                runOnUiThread(() -> {
                    statusText.setText("Connection failed: " + error);
                    connectButton.setEnabled(true);
                    stopButton.setEnabled(false);
                    Toast.makeText(MainActivity.this, 
                        "Failed to connect: " + error, Toast.LENGTH_LONG).show();
                });
            }
        });
    }
    
    private void sendMessageToRealtime() {
        String message = messageInput.getText().toString().trim();
        
        if (message.isEmpty()) {
            Toast.makeText(this, "Please enter a message", Toast.LENGTH_SHORT).show();
            return;
        }
        
        if (realtimeHelper == null || !realtimeHelper.isConnected()) {
            Toast.makeText(this, "Not connected to Realtime API", Toast.LENGTH_SHORT).show();
            return;
        }
        
        // Clear previous response
        currentResponse.setLength(0);
        
        // Disable send button while processing
        sendButton.setEnabled(false);
        statusText.setText("AI is responding...");
        // No subtitles shown in UI
        
        // Send message to Realtime API
        realtimeHelper.sendTextMessage(message, new RealtimeRobotHelper.ResponseCallback() {
            @Override
            public void onTextDelta(String text) { /* subtitles disabled */ }
            
            @Override
            public void onResponseComplete() {
                runOnUiThread(() -> {
                    statusText.setText("Ready");
                    sendButton.setEnabled(true);
                    messageInput.setText("");
                    
                    // Don't use TTS - OpenAI's voice is already being played via AudioTrack
                });
            }
            
            @Override
            public void onError(String error) {
                runOnUiThread(() -> {
                    statusText.setText("Error occurred");
                    sendButton.setEnabled(true);
                    
                    // Play error motion
                    if (mRobot != null && mRobot.isKiWiServiceReady()) {
                        // Motions disabled
                    }
                });
            }
            
            @Override
            public void onUserSpeaking(boolean isSpeaking) {
                runOnUiThread(() -> {
                    if (isSpeaking) {
                        statusText.setText("Listening to you...");
                    } else {
                        statusText.setText("Processing your speech...");
                    }
                });
            }
        });
    }
    
    private void toggleVoiceInput() {
        if (realtimeHelper == null || !realtimeHelper.isConnected()) {
            Toast.makeText(this, "Not connected to Realtime API", Toast.LENGTH_SHORT).show();
            return;
        }
        
        if (realtimeHelper.isRecording()) {
            // Stop recording
            realtimeHelper.stopVoiceInput();
            voiceButton.setText("🎤\nTap to Talk");
            voiceButton.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF4CAF50));
            statusText.setText("Processing...");
            conversationText.setText("🤔 Thinking...");
        } else {
            // Check permission first
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED) {
                requestAudioPermission();
                return;
            }
            
            // Start a fresh conversation (clear prior context), then start recording
            if (realtimeHelper != null) {
                realtimeHelper.startNewConversation();
            }
            try { UnityFaceManager.getInstance().showUnity(); } catch (Exception ignored) {}
            // Start recording with response callback
            realtimeHelper.startVoiceInput();
            voiceButton.setText("🔴 Listening...");
            voiceButton.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFFFF0000));
            statusText.setText("Listening... Speak now!");
            conversationText.setText("🎤 Listening to you...");
            
            // Visual feedback gesture removed per spec (no auto 'listen to song')
            
            // Clear previous response
            currentResponse.setLength(0);
            
            // Set up response callback for voice input
            realtimeHelper.setResponseCallback(new RealtimeRobotHelper.ResponseCallback() {
                @Override
                public void onTextDelta(String text) {
                    runOnUiThread(() -> {
                        // subtitles disabled; keep status only if desired
                        statusText.setText("AI is speaking...");
                    });
                }
                
                @Override
                public void onResponseComplete() {
                    runOnUiThread(() -> {
                        statusText.setText("Ready for next conversation");
                        // The audio response is already being played via AudioTrack from OpenAI
                    });
                }
                
                @Override
                public void onError(String error) {
                    runOnUiThread(() -> {
                        statusText.setText("Error occurred");
                        
                        // Play error motion
                        if (mRobot != null && mRobot.isKiWiServiceReady()) {
                            // Motions disabled
                        }
                    });
                }
                
                @Override
                public void onUserSpeaking(boolean isSpeaking) {
                    runOnUiThread(() -> {
                        if (isSpeaking) {
                            conversationText.setText("🎤 You are speaking...");
                        } else {
                            conversationText.setText("🤔 Processing...");
                        }
                    });
                }
            });
        }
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
        
        // Disconnect Realtime API
        if (realtimeHelper != null) {
            realtimeHelper.disconnect();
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
