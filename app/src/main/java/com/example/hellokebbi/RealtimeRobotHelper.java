package com.example.hellokebbi;

import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.NoiseSuppressor;
import android.media.audiofx.AutomaticGainControl;
import android.media.MediaRecorder;
import android.util.Base64;
import android.util.Log;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.nuwarobotics.service.agent.NuwaRobotAPI;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import okhttp3.Response;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import java.util.concurrent.TimeUnit;

/**
 * Helper class for OpenAI Realtime API integration using WebSocket
 * Provides low-latency conversation capabilities with robot gestures
 */
public class RealtimeRobotHelper {
    private static final String TAG = "RealtimeRobotHelper";
    
    private final Context context;
    private final String apiKey;
    private final NuwaRobotAPI robotAPI;
    private final FaceExpressionManager faceManager;
    private final OkHttpClient httpClient;
    private final Gson gson;
    private final ExecutorService executorService;
    
    // Connection retry settings
    private static final int MAX_RETRY_ATTEMPTS = 3;
    private static final long INITIAL_RETRY_DELAY_MS = 1000;
    private int currentRetryAttempt = 0;
    private long currentRetryDelay = INITIAL_RETRY_DELAY_MS;
    
    private WebSocket webSocket;
    private boolean isConnected = false;
    
    // Conversation state machine
    private enum ConversationState { IDLE, LISTENING, RESPONDING, STOPPED }
    private volatile ConversationState conversationState = ConversationState.IDLE;
    private volatile boolean stopRequested = false;
    
    // Audio recording
    private AudioRecord audioRecord;
    private boolean isRecording = false;
    private Thread recordingThread;
    private static final int SAMPLE_RATE = 24000; // 24kHz as required by Realtime API
    private static final int CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO;
    private static final int AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT;
    private static final int AUDIO_CHUNK_DURATION_MS = 100; // Send audio every 100ms to reduce load
    private ExecutorService audioExecutor;
    
    // Audio playback
    private AudioTrack audioTrack;
    private boolean isPlayingAudio = false;
    private Thread playbackThread;
    private static final int OUTPUT_SAMPLE_RATE = 24000; // OpenAI outputs 24kHz
    private volatile boolean isAssistantSpeaking = false;
    private AudioManager audioManager;
    private AcousticEchoCanceler echoCanceler;
    private NoiseSuppressor noiseSuppressor;
    private AutomaticGainControl automaticGainControl;
    private volatile boolean hasAudioSinceStart = false;
    
    // Callbacks
    private ConnectionCallback connectionCallback;
    private ResponseCallback responseCallback;
    
    // Session configuration
    private Map<String, Object> sessionConfig;
    
    // Tool definitions for robot control
    private List<Map<String, Object>> toolDefinitions;
    
    /**
     * Initialize the Realtime helper
     */
    public RealtimeRobotHelper(Context context, String apiKey, NuwaRobotAPI robotAPI) {
        this.context = context;
        this.apiKey = apiKey;
        this.robotAPI = robotAPI;
        this.faceManager = new FaceExpressionManager(context, robotAPI);
        
        // Configure OkHttpClient with proper timeouts
        this.httpClient = new OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .pingInterval(20, TimeUnit.SECONDS) // Keep connection alive
            .build();
            
        this.gson = new Gson();
        this.executorService = Executors.newSingleThreadExecutor();
        this.audioExecutor = Executors.newSingleThreadExecutor();
        this.audioManager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        
        initializeTools();
        initializeSessionConfig();
        initializeAudioTrack();
    }
    
    /**
     * Initialize tool definitions for robot control
     */
    private void initializeTools() {
        toolDefinitions = new ArrayList<>();
        
        // Motion control tool
        Map<String, Object> playMotionTool = new HashMap<>();
        playMotionTool.put("type", "function");
        playMotionTool.put("name", "play_motion");
        playMotionTool.put("description", "Play a robot gesture or motion");
        
        Map<String, Object> motionParams = new HashMap<>();
        Map<String, Object> motionNameParam = new HashMap<>();
        motionNameParam.put("type", "string");
        motionNameParam.put("description", "Motion name: happy, sad, dance, wave, think, angry, scared, greeting, goodbye, bow, clap, read, drink, eat, photo, listen, raise_right_hand, raise_left_hand, raise_both_hands, point_right, point_left, hands_up");
        motionParams.put("motion_name", motionNameParam);
        
        Map<String, Object> motionProperties = new HashMap<>();
        motionProperties.put("type", "object");
        motionProperties.put("properties", motionParams);
        motionProperties.put("required", Arrays.asList("motion_name"));
        
        playMotionTool.put("parameters", motionProperties);
        toolDefinitions.add(playMotionTool);
        
        // Face expression tool
        Map<String, Object> faceExpressionTool = new HashMap<>();
        faceExpressionTool.put("type", "function");
        faceExpressionTool.put("name", "set_face_expression");
        faceExpressionTool.put("description", "Set robot face expression");
        
        Map<String, Object> faceParams = new HashMap<>();
        Map<String, Object> expressionNameParam = new HashMap<>();
        expressionNameParam.put("type", "string");
        expressionNameParam.put("description", "Expression: happy, sad, angry, surprised, fear, think, very_happy, very_sad, laugh, grimace, shy");
        faceParams.put("expression_name", expressionNameParam);
        
        Map<String, Object> faceProperties = new HashMap<>();
        faceProperties.put("type", "object");
        faceProperties.put("properties", faceParams);
        faceProperties.put("required", Arrays.asList("expression_name"));
        
        faceExpressionTool.put("parameters", faceProperties);
        toolDefinitions.add(faceExpressionTool);
    }
    
    /**
     * Initialize session configuration
     */
    private void initializeSessionConfig() {
        sessionConfig = new HashMap<>();
        sessionConfig.put("model", "gpt-4o-realtime-preview-2024-10-01");
        sessionConfig.put("voice", "alloy");
        sessionConfig.put("instructions", "あなたはKebbiという親しみやすいロボットアシスタントです。必ず日本語だけで丁寧に回答してください。ユーザーが英語など他言語で話しても、日本語で要約・説明して返答します。英単語やフレーズを不要に混在させないでください。会話は自然体で、適切にジェスチャーや表情を組み合わせてください。");
        sessionConfig.put("tools", toolDefinitions);
        
        // Enable audio input and output for speech-to-speech
        sessionConfig.put("modalities", Arrays.asList("text", "audio"));
        
        // Server-side voice activity detection for natural turn-taking
        Map<String, Object> turnDetection = new HashMap<>();
        turnDetection.put("type", "server_vad");
        turnDetection.put("threshold", 0.5);
        turnDetection.put("prefix_padding_ms", 300);
        turnDetection.put("silence_duration_ms", 500);
        sessionConfig.put("turn_detection", turnDetection);
        
        // Audio format configuration
        sessionConfig.put("input_audio_format", "pcm16");
        sessionConfig.put("output_audio_format", "pcm16");
        // Avoid Java 9+ Map.of for Android 9 compatibility
        Map<String, Object> transcriptionCfg = new HashMap<>();
        transcriptionCfg.put("model", "whisper-1");
        sessionConfig.put("input_audio_transcription", transcriptionCfg);
        sessionConfig.put("temperature", 0.6);
    }
    
    /**
     * Connect to OpenAI Realtime API
     */
    public void connect(ConnectionCallback callback) {
        this.connectionCallback = callback;
        currentRetryAttempt = 0;
        currentRetryDelay = INITIAL_RETRY_DELAY_MS;
        
        connectWithRetry();
    }
    
    private void connectWithRetry() {
        try {
            // Build WebSocket URL with model parameter
            String wsUrl = "wss://api.openai.com/v1/realtime?model=gpt-4o-realtime-preview-2024-10-01";
            
            Log.d(TAG, "Connecting to WebSocket: " + wsUrl + " (attempt " + (currentRetryAttempt + 1) + "/" + MAX_RETRY_ATTEMPTS + ")");
            
            // Validate API key
            if (apiKey == null || apiKey.isEmpty() || apiKey.equals("YOUR_API_KEY_HERE")) {
                Log.e(TAG, "Invalid API key");
                if (connectionCallback != null) {
                    connectionCallback.onError("Invalid API key. Please check your API key configuration.");
                }
                return;
            }
            
            // Create WebSocket request with proper headers
            Request request = new Request.Builder()
                .url(wsUrl)
                .addHeader("Authorization", "Bearer " + apiKey)
                .addHeader("OpenAI-Beta", "realtime=v1")
                .build();
            
            // Create WebSocket listener
            WebSocketListener listener = new WebSocketListener() {
                @Override
                public void onOpen(WebSocket webSocket, Response response) {
                    Log.d(TAG, "WebSocket connected successfully");
                    Log.d(TAG, "Response code: " + response.code());
                    isConnected = true;
                    conversationState = ConversationState.IDLE;
                    stopRequested = false;
                    
                    // Don't send session config yet - wait for session.created event
                    Log.d(TAG, "Waiting for session.created event...");
                }
                
                @Override
                public void onMessage(WebSocket webSocket, String text) {
                    try {
                        Log.d(TAG, "Received WebSocket message: " + text);
                        JSONObject event = new JSONObject(text);
                        handleRealtimeEvent(event);
                    } catch (JSONException e) {
                        Log.e(TAG, "Error parsing WebSocket message: " + text, e);
                    }
                }
                
                @Override
                public void onClosing(WebSocket webSocket, int code, String reason) {
                    Log.d(TAG, "WebSocket closing: " + reason);
                    isConnected = false;
                }
                
                @Override
                public void onClosed(WebSocket webSocket, int code, String reason) {
                    Log.d(TAG, "WebSocket closed: " + reason);
                    isConnected = false;
                }
                
                @Override
                public void onFailure(WebSocket webSocket, Throwable t, Response response) {
                    isConnected = false;
                    
                    String errorMsg = "Connection failed: " + t.getMessage();
                    int responseCode = 0;
                    
                    if (response != null) {
                        responseCode = response.code();
                        errorMsg += " (HTTP " + responseCode + ")";
                        
                        // Try to get error body for more details
                        try {
                            if (response.body() != null) {
                                String errorBody = response.body().string();
                                Log.e(TAG, "Error response body: " + errorBody);
                                if (errorBody.contains("Invalid") || errorBody.contains("Unauthorized")) {
                                    errorMsg = "Authentication failed. Please check your API key.";
                                }
                            }
                        } catch (Exception e) {
                            // Ignore
                        }
                    }
                    
                    Log.e(TAG, "WebSocket error: " + errorMsg, t);
                    
                    // Check if we should retry
                    if (shouldRetry(responseCode, t) && currentRetryAttempt < MAX_RETRY_ATTEMPTS - 1) {
                        currentRetryAttempt++;
                        Log.d(TAG, "Retrying connection in " + currentRetryDelay + "ms...");
                        
                        // Schedule retry
                        executorService.execute(() -> {
                            try {
                                Thread.sleep(currentRetryDelay);
                                currentRetryDelay *= 2; // Exponential backoff
                                connectWithRetry();
                            } catch (InterruptedException e) {
                                Log.e(TAG, "Retry interrupted", e);
                            }
                        });
                    } else {
                        // Max retries reached or non-retryable error
                        if (connectionCallback != null) {
                            connectionCallback.onError(errorMsg);
                        }
                    }
                }
            };
            
            // Establish WebSocket connection
            webSocket = httpClient.newWebSocket(request, listener);
            
        } catch (Exception e) {
            Log.e(TAG, "Failed to connect", e);
            if (connectionCallback != null) {
                connectionCallback.onError("Connection failed: " + e.getMessage());
            }
        }
    }
    
    /**
     * Check if connection error is retryable
     */
    private boolean shouldRetry(int responseCode, Throwable t) {
        // Don't retry on authentication errors
        if (responseCode == 401 || responseCode == 403) {
            return false;
        }
        
        // Retry on network errors
        if (t instanceof java.net.UnknownHostException ||
            t instanceof java.net.SocketTimeoutException ||
            t instanceof java.io.IOException) {
            return true;
        }
        
        // Retry on 5xx server errors
        return responseCode >= 500 && responseCode < 600;
    }
    
    /**
     * Send session configuration to establish the session
     */
    private void sendSessionUpdate() {
        Map<String, Object> sessionEvent = new HashMap<>();
        sessionEvent.put("type", "session.update");
        sessionEvent.put("session", sessionConfig);
        
        sendEvent(sessionEvent);
        Log.d(TAG, "Session configuration sent");
    }
    
    
    
    
    /**
     * Handle Realtime API events
     */
    private void handleRealtimeEvent(JSONObject event) {
        try {
            String type = event.getString("type");
            Log.d(TAG, "Handling event type: " + type);
            
            switch (type) {
                case "session.created":
                    Log.d(TAG, "Session created - sending session configuration");
                    sendSessionUpdate();
                    break;
                    
                case "session.updated":
                    Log.d(TAG, "Session updated - connection ready");
                    if (connectionCallback != null) {
                        connectionCallback.onConnected();
                    }
                    break;
                    
                case "response.audio.delta":
                    handleAudioDelta(event);
                    break;
                    
                case "response.audio.done":
                    handleAudioDone(event);
                    break;
                    
                case "response.text.delta":
                    handleTextDelta(event);
                    break;
                    
                case "response.audio_transcript.delta":
                    handleAudioTranscriptDelta(event);
                    break;
                    
                case "response.audio_transcript.done":
                    handleAudioTranscriptDone(event);
                    break;
                    
                case "response.created":
                    Log.d(TAG, "Response started");
                    conversationState = ConversationState.RESPONDING;
                    break;
                    
                case "input_audio_buffer.speech_started":
                    handleSpeechStarted(event);
                    break;
                    
                case "input_audio_buffer.speech_stopped":
                    handleSpeechStopped(event);
                    break;
                    
                case "response.function_call_arguments.done":
                    handleFunctionCall(event);
                    break;
                    
                case "input_audio_buffer.committed":
                    Log.d(TAG, "Audio buffer committed - processing audio");
                    break;
                    
                case "conversation.item.created":
                    Log.d(TAG, "Conversation item created");
                    break;
                    
                case "response.done":
                    handleResponseDone(event);
                    break;
                    
                case "error":
                    handleError(event);
                    break;
                    
                default:
                    Log.d(TAG, "Unhandled event type: " + type);
            }
        } catch (Exception e) {
            Log.e(TAG, "Error handling event", e);
        }
    }
    
    /**
     * Handle audio delta events for speech output
     */
    private void handleAudioDelta(JSONObject event) throws JSONException {
        if (event.has("delta")) {
            String audioDelta = event.getString("delta");
            
            // Decode base64 to PCM bytes
            byte[] audioData = Base64.decode(audioDelta, Base64.DEFAULT);
            
            Log.d(TAG, "Audio delta received: " + audioData.length + " bytes");
            
            // Start audio playback if not already started
            if (!isPlayingAudio) {
                isPlayingAudio = true;
                isAssistantSpeaking = true; // gate microphone to prevent feedback
                conversationState = ConversationState.RESPONDING;
                startAudioPlayback();
                
                // Trigger a random gesture when response starts
                triggerResponseGesture();
            }
            
            // Play audio immediately
            if (audioTrack != null && audioTrack.getState() == AudioTrack.STATE_INITIALIZED) {
                audioTrack.write(audioData, 0, audioData.length);
            }
        } else {
            Log.w(TAG, "Audio delta event missing 'delta' field");
        }
    }
    
    /**
     * Handle audio done event
     */
    private void handleAudioDone(JSONObject event) throws JSONException {
        Log.d(TAG, "Audio streaming completed");
        
        // Stop audio playback after a short delay to play remaining buffer
        executorService.execute(() -> {
            try {
                Thread.sleep(500); // Allow last chunks to play
                stopAudioPlayback();
                isAssistantSpeaking = false; // allow microphone again
                if (conversationState == ConversationState.RESPONDING) {
                    conversationState = ConversationState.IDLE;
                }
                // Log output language after playback is done
                String outText = assistantTextBuffer.toString();
                if (!outText.isEmpty()) {
                    String outLang = detectLanguageSimple(outText);
                    Log.d(TAG, "Detected output language: " + outLang + ", text='" + outText + "'");
                }
                assistantTextBuffer.setLength(0);
            } catch (InterruptedException e) {
                Log.e(TAG, "Interrupted while stopping audio", e);
            }
        });
    }
    
    /**
     * Initialize AudioTrack for PCM playback
     */
    private void initializeAudioTrack() {
        int bufferSize = AudioTrack.getMinBufferSize(
            OUTPUT_SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        );
        
        // Use double buffer size for smoother playback
        bufferSize = bufferSize * 2;
        
        try {
            audioTrack = new AudioTrack(
                AudioManager.STREAM_MUSIC,
                OUTPUT_SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSize,
                AudioTrack.MODE_STREAM
            );
            
            Log.d(TAG, "AudioTrack initialized with buffer size: " + bufferSize);
        } catch (Exception e) {
            Log.e(TAG, "Failed to initialize AudioTrack", e);
        }
    }
    
    /**
     * Start audio playback
     */
    private void startAudioPlayback() {
        if (audioTrack != null && audioTrack.getState() == AudioTrack.STATE_INITIALIZED) {
            audioTrack.play();
            Log.d(TAG, "AudioTrack playback started");
        }
    }
    
    /**
     * Stop audio playback
     */
    private void stopAudioPlayback() {
        if (audioTrack != null && audioTrack.getState() == AudioTrack.STATE_INITIALIZED) {
            audioTrack.stop();
            audioTrack.flush();
            Log.d(TAG, "AudioTrack playback stopped");
        }
        isPlayingAudio = false;
    }
    
    /**
     * Trigger a random gesture during response
     */
    private void triggerResponseGesture() {
        if (robotAPI == null || !robotAPI.isKiWiServiceReady()) return;
        
        // Array of talking/thinking gestures
        String[] responseGestures = {
            "888_ML_Nod_21",          // Nodding
            "888_ML_Thinksol_21",     // Thinking
            "888_ML_Openarm_11",      // Open arms
            "666_LE_ListenSong",      // Listening
            "888_ML_Explain_13"       // Explaining
        };
        
        // Pick a random gesture
        int randomIndex = (int) (Math.random() * responseGestures.length);
        String gesture = responseGestures[randomIndex];
        
        executorService.execute(() -> {
            robotAPI.motionPlay(gesture, false); // Non-blocking
            Log.d(TAG, "Playing response gesture: " + gesture);
        });
    }
    
    /**
     * Handle text delta events
     */
    private void handleTextDelta(JSONObject event) throws JSONException {
        if (event.has("delta")) {
            String textDelta = event.getString("delta");
            Log.d(TAG, "Text delta received: '" + textDelta + "'");
            
            // Accumulate assistant output for language logging
            assistantTextBuffer.append(textDelta);

            if (responseCallback != null) {
                responseCallback.onTextDelta(textDelta);
            }
        } else {
            Log.w(TAG, "Text delta event missing 'delta' field");
        }
    }
    
    private StringBuilder transcriptBuffer = new StringBuilder();
    private StringBuilder assistantTextBuffer = new StringBuilder();

    // Simple language detector (JA vs non-JA) for logging
    private String detectLanguageSimple(String text) {
        if (text == null || text.isEmpty()) return "und";
        int ja = 0; int en = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ((c >= '\u3040' && c <= '\u309F') || // Hiragana
                (c >= '\u30A0' && c <= '\u30FF') || // Katakana
                (c >= '\u4E00' && c <= '\u9FFF')) { // CJK Unified
                ja++;
            } else if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) {
                en++;
            }
        }
        int total = ja + en;
        if (total == 0) return "und";
        double ratio = (double) ja / (double) total;
        return ratio >= 0.5 ? "ja" : "non-ja";
    }
    
    /**
     * Handle audio transcript delta events
     */
    private void handleAudioTranscriptDelta(JSONObject event) throws JSONException {
        if (event.has("delta")) {
            String transcriptDelta = event.getString("delta");
            Log.d(TAG, "Audio transcript delta: '" + transcriptDelta + "'");
            
            // Accumulate transcript
            transcriptBuffer.append(transcriptDelta);
            
            if (responseCallback != null) {
                responseCallback.onTextDelta(transcriptDelta);
            }
        } else {
            Log.w(TAG, "Audio transcript delta event missing 'delta' field");
        }
    }
    
    /**
     * Handle audio transcript done event
     */
    private void handleAudioTranscriptDone(JSONObject event) throws JSONException {
        String fullTranscript = transcriptBuffer.toString();
        Log.d(TAG, "Audio transcript complete: " + fullTranscript);
        String inLang = detectLanguageSimple(fullTranscript);
        Log.d(TAG, "Detected input language: " + inLang);
        
        // Don't use TTS - we're playing OpenAI's audio directly
        // Just clear the transcript buffer
        transcriptBuffer.setLength(0);
    }
    
    /**
     * Handle speech started event
     */
    private void handleSpeechStarted(JSONObject event) {
        Log.d(TAG, "User started speaking");
        
        // Stop any ongoing robot motion or TTS
        if (robotAPI != null && robotAPI.isKiWiServiceReady()) {
            robotAPI.motionStop(true);
            robotAPI.stopTTS();
        }
        
        conversationState = ConversationState.LISTENING;
        if (responseCallback != null) {
            responseCallback.onUserSpeaking(true);
        }
    }
    
    /**
     * Handle speech stopped event
     */
    private void handleSpeechStopped(JSONObject event) {
        Log.d(TAG, "User stopped speaking");
        if (conversationState == ConversationState.LISTENING) {
            conversationState = ConversationState.IDLE;
        }
        if (responseCallback != null) {
            responseCallback.onUserSpeaking(false);
        }
    }
    
    /**
     * Handle function calls
     */
    private void handleFunctionCall(JSONObject event) throws JSONException {
        if (!event.has("call_id") || !event.has("name") || !event.has("arguments")) {
            Log.e(TAG, "Function call event missing required fields: " + event.toString());
            return;
        }
        
        String callId = event.getString("call_id");
        String name = event.getString("name");
        String arguments = event.getString("arguments");
        
        Log.d(TAG, "Function call - name: " + name + ", args: " + arguments);
        
        executorService.execute(() -> {
            try {
                JSONObject args = new JSONObject(arguments);
                Map<String, Object> result = new HashMap<>();
                result.put("success", true);
                
                switch (name) {
                    case "play_motion":
                        if (args.has("motion_name")) {
                            String motionName = args.getString("motion_name");
                            playMotion(motionName);
                            result.put("message", "Playing motion: " + motionName);
                        } else {
                            result.put("success", false);
                            result.put("error", "Missing motion_name parameter");
                        }
                        break;
                        
                    case "set_face_expression":
                        if (args.has("expression_name")) {
                            String expression = args.getString("expression_name");
                            setFaceExpression(expression);
                            result.put("message", "Set expression: " + expression);
                        } else {
                            result.put("success", false);
                            result.put("error", "Missing expression_name parameter");
                        }
                        break;
                        
                    default:
                        result.put("success", false);
                        result.put("error", "Unknown function: " + name);
                        Log.w(TAG, "Unknown function call: " + name);
                }
                
                Log.d(TAG, "Function result: " + gson.toJson(result));
                
                // Send function result using the correct format
                Map<String, Object> resultEvent = new HashMap<>();
                resultEvent.put("type", "conversation.item.create");
                
                Map<String, Object> item = new HashMap<>();
                item.put("type", "function_call_output");
                item.put("call_id", callId);
                item.put("output", gson.toJson(result));
                
                resultEvent.put("item", item);
                sendEvent(resultEvent);
                
                // Trigger response generation
                Map<String, Object> responseEvent = new HashMap<>();
                responseEvent.put("type", "response.create");
                sendEvent(responseEvent);
                
            } catch (Exception e) {
                Log.e(TAG, "Error handling function call: " + name, e);
                
                // Send error result
                try {
                    Map<String, Object> errorResult = new HashMap<>();
                    errorResult.put("success", false);
                    errorResult.put("error", "Function execution failed: " + e.getMessage());
                    
                    Map<String, Object> resultEvent = new HashMap<>();
                    resultEvent.put("type", "conversation.item.create");
                    
                    Map<String, Object> item = new HashMap<>();
                    item.put("type", "function_call_output");
                    item.put("call_id", callId);
                    item.put("output", gson.toJson(errorResult));
                    
                    resultEvent.put("item", item);
                    sendEvent(resultEvent);
                } catch (Exception sendError) {
                    Log.e(TAG, "Failed to send error result", sendError);
                }
            }
        });
    }
    
    /**
     * Handle response done event
     */
    private void handleResponseDone(JSONObject event) {
        if (responseCallback != null) {
            responseCallback.onResponseComplete();
        }
        if (conversationState == ConversationState.RESPONDING) {
            conversationState = ConversationState.IDLE;
        }
    }
    
    /**
     * Handle error events
     */
    private void handleError(JSONObject event) throws JSONException {
        JSONObject error = event.getJSONObject("error");
        String message = error.getString("message");
        
        Log.e(TAG, "Realtime API error: " + message);
        
        if (responseCallback != null) {
            responseCallback.onError(message);
        }
    }
    
    /**
     * Play robot motion
     */
    private void playMotion(String motionName) {
        // Map motion names to actual robot motion IDs
        Map<String, String> motionMap = new HashMap<>();
        motionMap.put("happy", "joyH_Cheer");
        motionMap.put("sad", "001_S2_Sad");
        motionMap.put("dance", "666_PE_Dance02");
        motionMap.put("wave", "888_ML_Crazywavehi_03");
        motionMap.put("think", "888_ML_Thinksol_21");
        motionMap.put("angry", "888_ML_Angrypoint_11");
        motionMap.put("scared", "888_ML_Scared2_19");
        motionMap.put("greeting", "888_ML_Lhandshake_08");
        motionMap.put("goodbye", "666_RE_Bye");
        motionMap.put("bow", "666_RE_Bow");
        motionMap.put("clap", "888_ML_Tinyclap_25");
        motionMap.put("read", "666_LE_Read");
        motionMap.put("drink", "888_ML_Drinktea_04");
        motionMap.put("eat", "888_ML_Eat_08");
        motionMap.put("photo", "667_P4_TakePhoto");
        motionMap.put("listen", "666_LE_ListenSong");
        
        // Add specific arm movements
        motionMap.put("raise_right_hand", "666_LO_WaveHandR");  // Wave right hand
        motionMap.put("raise_left_hand", "666_LO_WaveHandL");   // Wave left hand  
        motionMap.put("raise_both_hands", "888_ML_Openarm_11"); // Open both arms
        motionMap.put("point_right", "666_LO_PointR");          // Point right
        motionMap.put("point_left", "666_LO_PointL");           // Point left
        motionMap.put("hands_up", "888_ML_Surrender_22");       // Both hands up
        
        String robotMotion = motionMap.getOrDefault(motionName, "888_ML_Nod_21");
        
        if (robotAPI != null && robotAPI.isKiWiServiceReady()) {
            robotAPI.motionPlay(robotMotion, true);
            Log.d(TAG, "Playing motion: " + motionName + " -> " + robotMotion);
        }
    }
    
    /**
     * Set face expression
     */
    private void setFaceExpression(String expression) {
        if (faceManager != null) {
            faceManager.showExpression(expression);
            Log.d(TAG, "Setting face expression: " + expression);
        }
    }
    
    /**
     * Send text message (optional - mainly for voice-based interaction)
     */
    public void sendTextMessage(String text, ResponseCallback callback) {
        this.responseCallback = callback;
        
        try {
            // Create conversation item
            Map<String, Object> itemEvent = new HashMap<>();
            itemEvent.put("type", "conversation.item.create");
            
            Map<String, Object> item = new HashMap<>();
            item.put("type", "message");
            item.put("role", "user");
            
            List<Map<String, Object>> content = new ArrayList<>();
            Map<String, Object> textContent = new HashMap<>();
            textContent.put("type", "input_text");
            textContent.put("text", text);
            content.add(textContent);
            
            item.put("content", content);
            itemEvent.put("item", item);
            
            sendEvent(itemEvent);
            
            // Trigger response generation
            Map<String, Object> responseEvent = new HashMap<>();
            responseEvent.put("type", "response.create");
            
            sendEvent(responseEvent);
            
        } catch (Exception e) {
            Log.e(TAG, "Failed to send text message", e);
            if (callback != null) {
                callback.onError("Failed to send message: " + e.getMessage());
            }
        }
    }
    
    /**
     * Send event to server via WebSocket
     */
    private void sendEvent(Map<String, Object> event) {
        if (webSocket != null && isConnected) {
            String json = gson.toJson(event);
            Log.d(TAG, "Sending event: " + event.get("type"));
            Log.d(TAG, "Event JSON: " + json);
            
            boolean sent = webSocket.send(json);
            if (!sent) {
                Log.e(TAG, "Failed to send event: " + event.get("type"));
            } else {
                Log.d(TAG, "Successfully sent event: " + event.get("type"));
            }
        } else {
            Log.w(TAG, "WebSocket not ready for event: " + event.get("type") + 
                  " (connected: " + isConnected + ", webSocket: " + (webSocket != null) + ")");
        }
    }
    
    /**
     * Start audio capture from microphone
     */
    public void startVoiceInput() {
        if (isRecording) {
            Log.w(TAG, "Already recording");
            return;
        }
        if (!isConnected) {
            Log.w(TAG, "Not connected; cannot start recording");
            return;
        }
        if (conversationState == ConversationState.RESPONDING) {
            Log.w(TAG, "Assistant is speaking; defer recording start");
            return;
        }
        
        int bufferSize = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT);
        if (bufferSize == AudioRecord.ERROR || bufferSize == AudioRecord.ERROR_BAD_VALUE) {
            Log.e(TAG, "Invalid buffer size");
            return;
        }
        
        // Ensure buffer is at least 250ms worth of audio for optimal streaming
        int optimalBufferSize = SAMPLE_RATE / 4; // 250ms at 24kHz
        bufferSize = Math.max(bufferSize, optimalBufferSize * 2); // Double for 16-bit samples
        
        try {
            audioRecord = new AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                SAMPLE_RATE,
                CHANNEL_CONFIG,
                AUDIO_FORMAT,
                bufferSize
            );
            
            if (audioRecord.getState() != AudioRecord.STATE_INITIALIZED) {
                Log.e(TAG, "AudioRecord initialization failed");
                return;
            }
            
            // Enable audio processing/effects for echo cancellation
            try {
                if (audioManager != null) {
                    audioManager.setMode(AudioManager.MODE_IN_COMMUNICATION);
                    audioManager.setSpeakerphoneOn(true);
                }
                int sessionId = audioRecord.getAudioSessionId();
                if (AcousticEchoCanceler.isAvailable()) {
                    echoCanceler = AcousticEchoCanceler.create(sessionId);
                    if (echoCanceler != null) echoCanceler.setEnabled(true);
                }
                if (NoiseSuppressor.isAvailable()) {
                    noiseSuppressor = NoiseSuppressor.create(sessionId);
                    if (noiseSuppressor != null) noiseSuppressor.setEnabled(true);
                }
                if (AutomaticGainControl.isAvailable()) {
                    automaticGainControl = AutomaticGainControl.create(sessionId);
                    if (automaticGainControl != null) automaticGainControl.setEnabled(true);
                }
            } catch (Exception e) {
                Log.w(TAG, "Audio effects init failed", e);
            }

            audioRecord.startRecording();
            isRecording = true;
            stopRequested = false;
            hasAudioSinceStart = false;
            conversationState = ConversationState.LISTENING;
            
            // Clear any previous audio buffer
            Map<String, Object> clearEvent = new HashMap<>();
            clearEvent.put("type", "input_audio_buffer.clear");
            sendEvent(clearEvent);
            
            // Start recording thread with optimized buffering
            recordingThread = new Thread(() -> {
                // Calculate buffer size for chunk duration
                int samplesPerChunk = (SAMPLE_RATE * AUDIO_CHUNK_DURATION_MS) / 1000;
                int chunkBufferSize = samplesPerChunk * 2; // 2 bytes per sample for 16-bit
                byte[] buffer = new byte[chunkBufferSize];
                
                Log.d(TAG, "Recording thread started, chunk duration: " + AUDIO_CHUNK_DURATION_MS + "ms, buffer size: " + chunkBufferSize + " bytes");
                
                long lastSendTime = System.currentTimeMillis();
                
                while (isRecording && audioRecord != null) {
                    try {
                        int totalBytesRead = 0;
                        int attempts = 0;
                        
                        // Try to fill the buffer completely
                        while (totalBytesRead < buffer.length && attempts < 10 && isRecording) {
                            int bytesRead = audioRecord.read(buffer, totalBytesRead, buffer.length - totalBytesRead);
                            
                            if (bytesRead > 0) {
                                totalBytesRead += bytesRead;
                            } else if (bytesRead < 0) {
                                Log.e(TAG, "AudioRecord read error: " + bytesRead);
                                return;
                            } else {
                                // No data available, wait a bit
                                Thread.sleep(5);
                                attempts++;
                            }
                        }
                        
                        if (totalBytesRead > 0 && isRecording) {
                            final int finalBytesRead = totalBytesRead;
                            final byte[] audioData = Arrays.copyOf(buffer, finalBytesRead);
                            
                            if (!isAssistantSpeaking) {
                                // Process audio in background to avoid blocking
                                audioExecutor.execute(() -> {
                                    try {
                                        // Base64 encode
                                        String base64Audio = Base64.encodeToString(audioData, Base64.NO_WRAP);
                                        
                                        // Send audio event
                                        Map<String, Object> audioEvent = new HashMap<>();
                                        audioEvent.put("type", "input_audio_buffer.append");
                                        audioEvent.put("audio", base64Audio);
                                        
                                        sendEvent(audioEvent);
                                        hasAudioSinceStart = true;
                                        
                                        Log.v(TAG, "Sent audio chunk: " + finalBytesRead + " bytes");
                                    } catch (Exception e) {
                                        Log.e(TAG, "Error sending audio chunk", e);
                                    }
                                });
                            } else {
                                Log.v(TAG, "Assistant speaking - mic chunk dropped (" + finalBytesRead + " bytes)");
                            }
                            
                            // Wait for next chunk time
                            long currentTime = System.currentTimeMillis();
                            long timeSinceLastSend = currentTime - lastSendTime;
                            if (timeSinceLastSend < AUDIO_CHUNK_DURATION_MS) {
                                Thread.sleep(AUDIO_CHUNK_DURATION_MS - timeSinceLastSend);
                            }
                            lastSendTime = System.currentTimeMillis();
                        }
                    } catch (InterruptedException e) {
                        Log.d(TAG, "Recording thread interrupted");
                        break;
                    } catch (Exception e) {
                        Log.e(TAG, "Error in recording thread", e);
                        break;
                    }
                }
                
                Log.d(TAG, "Recording thread finished");
            });
            
            recordingThread.start();
            Log.d(TAG, "Voice input started");
            
        } catch (SecurityException e) {
            Log.e(TAG, "Missing RECORD_AUDIO permission", e);
            if (responseCallback != null) {
                responseCallback.onError("Missing microphone permission");
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to start voice input", e);
            if (responseCallback != null) {
                responseCallback.onError("Failed to start voice input: " + e.getMessage());
            }
        }
    }
    
    /**
     * Stop audio capture
     */
    public void stopVoiceInput() {
        isRecording = false;
        
        if (recordingThread != null) {
            try {
                recordingThread.join(1000);
            } catch (InterruptedException e) {
                Log.e(TAG, "Recording thread interrupted", e);
            }
            recordingThread = null;
        }
        
        if (audioRecord != null) {
            try {
                if (audioRecord.getState() == AudioRecord.STATE_INITIALIZED) {
                    audioRecord.stop();
                }
                audioRecord.release();
            } catch (Exception e) {
                Log.e(TAG, "Error stopping AudioRecord", e);
            }
            audioRecord = null;
        }

        // Release audio effects and restore audio mode
        try {
            if (echoCanceler != null) { echoCanceler.setEnabled(false); echoCanceler.release(); echoCanceler = null; }
            if (noiseSuppressor != null) { noiseSuppressor.setEnabled(false); noiseSuppressor.release(); noiseSuppressor = null; }
            if (automaticGainControl != null) { automaticGainControl.setEnabled(false); automaticGainControl.release(); automaticGainControl = null; }
            if (audioManager != null) { audioManager.setMode(AudioManager.MODE_NORMAL); }
        } catch (Exception e) {
            Log.w(TAG, "Failed to release audio effects/mode", e);
        }
        
        // If a hard stop was requested, don't create a response
        if (stopRequested || conversationState == ConversationState.STOPPED) {
            Log.d(TAG, "Voice input stopped without creating response (stop requested)");
            Map<String, Object> clearEvent = new HashMap<>();
            clearEvent.put("type", "input_audio_buffer.clear");
            sendEvent(clearEvent);
            conversationState = ConversationState.IDLE;
            return;
        }

        // Only trigger response if we actually captured some audio
        if (hasAudioSinceStart) {
            Log.d(TAG, "Stopping voice input, committing audio buffer");
            Map<String, Object> commitEvent = new HashMap<>();
            commitEvent.put("type", "input_audio_buffer.commit");
            sendEvent(commitEvent);

            Log.d(TAG, "Audio buffer committed, scheduling response.create without blocking UI");
            executorService.execute(() -> {
                try {
                    Thread.sleep(100);
                } catch (InterruptedException ignored) {}

                Map<String, Object> responseEvent = new HashMap<>();
                responseEvent.put("type", "response.create");
                sendEvent(responseEvent);
                conversationState = ConversationState.RESPONDING;
                Log.d(TAG, "Voice input stopped and response.create event sent asynchronously");
            });
        } else {
            Log.d(TAG, "No audio captured; clearing buffer without creating response");
            Map<String, Object> clearEvent = new HashMap<>();
            clearEvent.put("type", "input_audio_buffer.clear");
            sendEvent(clearEvent);
            conversationState = ConversationState.IDLE;
        }
    }

    /**
     * Hard stop: cancel current/queued responses, stop playback, clear buffers.
     */
    public void stopConversation() {
        Log.d(TAG, "Hard stop requested: canceling conversation and playback");
        stopRequested = true;
        // Stop mic properly without creating a response
        if (isRecording || audioRecord != null) {
            stopVoiceInput();
        }
        
        // Cancel any assistant response on the server
        Map<String, Object> cancelEvent = new HashMap<>();
        cancelEvent.put("type", "response.cancel");
        sendEvent(cancelEvent);

        // Clear input buffer to avoid stray commits
        Map<String, Object> clearEvent = new HashMap<>();
        clearEvent.put("type", "input_audio_buffer.clear");
        sendEvent(clearEvent);

        // Stop local audio playback and robot motions
        stopAudioPlayback();
        isAssistantSpeaking = false;
        if (robotAPI != null && robotAPI.isKiWiServiceReady()) {
            try {
                robotAPI.stopTTS();
                robotAPI.motionStop(true);
            } catch (Exception e) {
                Log.w(TAG, "Failed to stop robot TTS/motion", e);
            }
        }

        conversationState = ConversationState.STOPPED;
        // After a hard stop, return to IDLE so user can resume
        conversationState = ConversationState.IDLE;
    }
    
    
    /**
     * Disconnect and cleanup
     */
    public void disconnect() {
        isConnected = false;
        stopRequested = true;
        
        // Stop voice input if active
        if (isRecording) {
            stopVoiceInput();
        }
        
        // Close WebSocket connection
        if (webSocket != null) {
            webSocket.close(1000, "Client disconnecting");
            webSocket = null;
        }
        
        // Clean up audio
        stopAudioPlayback();
        if (audioTrack != null) {
            audioTrack.release();
            audioTrack = null;
        }
        
        // Shutdown executors
        if (!executorService.isShutdown()) {
            executorService.shutdown();
        }
        if (audioExecutor != null && !audioExecutor.isShutdown()) {
            audioExecutor.shutdown();
        }
    }
    
    /**
     * Check if connected
     */
    public boolean isConnected() {
        return isConnected;
    }
    
    /**
     * Check if voice recording is active
     */
    public boolean isRecording() {
        return isRecording;
    }
    
    /**
     * Set response callback
     */
    public void setResponseCallback(ResponseCallback callback) {
        this.responseCallback = callback;
    }
    
    /**
     * Connection callback interface
     */
    public interface ConnectionCallback {
        void onConnected();
        void onError(String error);
    }
    
    /**
     * Response callback interface
     */
    public interface ResponseCallback {
        void onTextDelta(String text);
        void onResponseComplete();
        void onError(String error);
        void onUserSpeaking(boolean isSpeaking);
    }
}
