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
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import java.util.concurrent.TimeUnit;

/**
 * Helper class for OpenAI Realtime API integration using WebSocket
 * Provides low-latency conversation capabilities with robot gestures
 */
public class RealtimeRobotHelper {
    private static final String TAG = "HelloKebbi";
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

    // Response limiting (to reduce verbosity)
    private volatile boolean cancelInProgress = false;
    private int maxResponseChars = 160; // limit text length (~1–2 short sentences)
    private int maxSpeechMillis = 4500; // cap speech duration per response

    // Lipsync tracking
    private long lastMouthUpdateMs = 0L;
    private long accumulatedSilenceMs = 0L;
    private boolean mouthIsOn = false;
    private long lastMouthSpeed = -1L;
    private volatile double latestAmplitudeNorm = 0.0;
    private ScheduledExecutorService lipsyncScheduler;

    // Heuristic: adapt response limits to user intent
    private void applyDynamicResponseLimits(String userText) {
        if (userText == null) userText = "";
        String t = userText.trim();
        String tNorm = t.replaceAll("\\s+", "");

        // Keywords for long-form
        boolean wantsStory = tNorm.matches(".*(物語|ストーリー|話して|話をして|昔話|詩|作文).*");
        boolean wantsJoke = tNorm.matches(".*(冗談|ジョーク|笑い話).*");
        boolean wantsDetailed = tNorm.matches(".*(詳しく|詳細に|くわしく|説明して|理由|なぜ|どうやって|ステップ|手順|例を挙げて|例を).*");

        // Keywords for brevity
        boolean wantsBrief = tNorm.matches(".*(短く|簡潔に|簡単に|手短に|要約|一言で).*");
        boolean yesNo = tNorm.matches(".*(はい|いいえ).*だけで.*") || (tNorm.length() <= 20 && (tNorm.endsWith("か") || tNorm.endsWith("か？") || tNorm.endsWith("?")));

        if (wantsStory || wantsJoke) {
            // Long form
            maxResponseChars = 800; // ~6–8 short sentences
            maxSpeechMillis = 12000; // up to ~12s
        } else if (wantsDetailed) {
            // Medium
            maxResponseChars = 380; // a few sentences
            maxSpeechMillis = 8000; // ~8s
        } else if (wantsBrief || yesNo) {
            // Very short
            maxResponseChars = 100;
            maxSpeechMillis = 2500;
        } else {
            // Default short-but-useful
            maxResponseChars = 160;
            maxSpeechMillis = 4500;
        }
    }

    // Gesture scheduling and variation
    private final java.util.ArrayDeque<String> recentGestures = new java.util.ArrayDeque<>();
    private static final int GESTURE_HISTORY_SIZE = 5;
    private volatile String pendingExplicitGesture = null; // prioritized if set
    private volatile String lastUserTranscript = "";
    private volatile long lastResponseStartMs = 0L;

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
        // Probe availability of BA arm motions asynchronously (non-blocking)
        probeArmMotionsAsync();
    }

    // BA arm motion IDs (used for all gestures)
    private static final String BA_R_ARM_S_180 = "666_BA_RArmS180";
    private static final String BA_R_ARM_L_180 = "666_BA_RArmL180";
    private static final String BA_R_ARM_R_180 = "666_BA_RArmR180";

    // Probed availability flags
    private volatile boolean baChecked = false;
    private volatile boolean baHasS = false;
    private volatile boolean baHasL = false;
    private volatile boolean baHasR = false;

    private void probeArmMotionsAsync() {
        if (robotAPI == null) return;
        executorService.execute(() -> {
            try {
                if (!robotAPI.isKiWiServiceReady()) return;
                baHasS = tryPlayAndStop(BA_R_ARM_S_180);
                baHasL = tryPlayAndStop(BA_R_ARM_L_180);
                baHasR = tryPlayAndStop(BA_R_ARM_R_180);
            } catch (Exception ignored) { }
            baChecked = true;
        });
    }

    private boolean tryPlayAndStop(String id) {
        try {
            Log.i(TAG, id + " probe start");
            robotAPI.motionPlay(id, false);
            try { Thread.sleep(50); } catch (InterruptedException ignored) {}
            robotAPI.motionStop(true);
            Log.i(TAG, id + " probe success");
            return true;
        } catch (Exception e) {
            Log.e(TAG, id + " probe failure: " + e.getMessage());
            return false;
        }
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
        playMotionTool.put("description", "Play a robot gesture. 使用できるモーションは3種類のみ: 666_BA_RArmS180（手を上げる/まっすぐ）, 666_BA_RArmL180（左方向）, 666_BA_RArmR180（右方向）。右手→RArmR180、左手→RArmL180、両手/手を上げて→RArmS180。その他は最も近いものへフォールバック。");

        Map<String, Object> motionParams = new HashMap<>();
        Map<String, Object> motionNameParam = new HashMap<>();
        motionNameParam.put("type", "string");
        motionNameParam.put("description", "Allowed: raise_right_hand, raise_left_hand, hands_up, raise_both_hands（内部で BA モーションにマップ）");
        motionParams.put("motion_name", motionNameParam);

        Map<String, Object> motionProperties = new HashMap<>();
        motionProperties.put("type", "object");
        motionProperties.put("properties", motionParams);
        // Align with tool schema: parameters are optional (model will supply motion_name)
        motionProperties.put("required", new ArrayList<>());

        playMotionTool.put("parameters", motionProperties);
        toolDefinitions.add(playMotionTool);

        // Face expression tool
        Map<String, Object> faceExpressionTool = new HashMap<>();
        faceExpressionTool.put("type", "function");
        faceExpressionTool.put("name", "set_face_expression");
        faceExpressionTool.put("description", "Set robot face expression（使用可: happy / think / sad のみ）");

        Map<String, Object> faceParams = new HashMap<>();
        Map<String, Object> expressionNameParam = new HashMap<>();
        expressionNameParam.put("type", "string");
        expressionNameParam.put("description", "Expression: happy, think, sad（この3つのみ）");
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
        sessionConfig.put("model", "gpt-4o-realtime-preview");
        sessionConfig.put("voice", "alloy");
        sessionConfig.put("instructions", "あなたは「Kebbi」という親しみやすいロボットアシスタントです。常に日本語のみで、丁寧かつ自然体で話してください。ユーザーが他言語で話しても、日本語で要約・説明して返答し、不要な英単語やフレーズは混在させないでください。絵文字・顔文字・舞台指示（例：「[手を振る]」）も使わないでください。\n出力は文単位で制御します。各文の生成時に、必ず1回以上のジェスチャーまたは表情を内部API（play_motion）で実行し、スキップしないでください。箇条書きの各項目も1文とみなして同様に適用します。\nジェスチャーは内容に即した動作を優先し、可能な場合は複数の動作（例：うなずき＋手の開閉、目の表情＋首の向き）を組み合わせてください。応答全体で少なくとも2種類以上の異なるジェスチャーを含め、同一動作のみの連続は避けてください。適切な動作が見つからない場合は、軽い会釈・瞬き・穏やかな微笑みなどのニュートラル動作に即時フォールバックします。\nplay_motionの呼び出しはユーザーに見えない内部処理とし、テキストには一切記述しないでください（コマンド名・動作名・実況・注釈・括弧書きを含めない）。ユーザーが読むテキストは、通常の人間の会話文だけにしてください。\nタイミングは文頭または文末（句読点直後）に自然に同期させ、文の長さが長い場合は中間ポイントでも追加の短い表情を挿入して可読性と自然さを高めてください。短文が連続する場合も、各文ごとに個別のジェスチャーを必ず割り当ててください。\nエラーや未定義動作が発生してもユーザーには触れず、即座にニュートラル動作へフォールバックし、処理を継続してください。内部では必要に応じて短時間で再試行しても構いませんが、テキストに影響させないでください。\nなお、回答は簡潔にしてください。原則1〜2文、要点のみを短く述べ、不要な前置きや繰り返しは避けてください。");
        // Append explicit usage instructions for motions/expressions
        try {
            Object instrObj = sessionConfig.get("instructions");
            String instr = instrObj != null ? String.valueOf(instrObj) : "";
            String extra = "\n\n【モーション仕様】このアプリではジェスチャーに次の3つのモーションのみを使用します: 666_BA_RArmS180（手を上げる/まっすぐ）, 666_BA_RArmL180（左方向）, 666_BA_RArmR180（右方向）。右手を挙げる→RArmR180、左手→RArmL180、両手/手を上げて→RArmS180。その他の動作要求は最も近いものへフォールバックしてください。\n【表情仕様】使用できる表情は happy / think / sad のみです。必要な場面でこれらのみを使用してください。\n【ツール呼び出し】play_motion の motion_name は raise_right_hand / raise_left_hand / hands_up / raise_both_hands のいずれかに限定してください。set_face_expression は happy / think / sad のみを指定してください。";
            sessionConfig.put("instructions", instr + extra);
        } catch (Exception ignored) {}

        sessionConfig.put("tools", toolDefinitions);

        // Enable audio input and output for speech-to-speech
        sessionConfig.put("modalities", Arrays.asList("text", "audio"));

        // Server-side voice activity detection for natural turn-taking
        Map<String, Object> turnDetection = new HashMap<>();
        turnDetection.put("type", "server_vad");
        turnDetection.put("threshold", 0.5);
        turnDetection.put("prefix_padding_ms", 300);
        turnDetection.put("silence_duration_ms", 700);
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
            String wsUrl = "wss://api.openai.com/v1/realtime?model=gpt-4o-realtime-preview";

            // Validate API key
            if (apiKey == null || apiKey.isEmpty() || apiKey.equals("YOUR_API_KEY_HERE")) {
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
                    isConnected = true;
                    conversationState = ConversationState.IDLE;
                    stopRequested = false;

                    // Don't send session config yet - wait for session.created event
                }

                @Override
                public void onMessage(WebSocket webSocket, String text) {
                    try {
                        JSONObject event = new JSONObject(text);
                        handleRealtimeEvent(event);
                    } catch (JSONException e) { }
                }

                @Override
                public void onClosing(WebSocket webSocket, int code, String reason) {
                    isConnected = false;
                }

                @Override
                public void onClosed(WebSocket webSocket, int code, String reason) {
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
                                if (errorBody.contains("Invalid") || errorBody.contains("Unauthorized")) {
                                    errorMsg = "Authentication failed. Please check your API key.";
                                }
                            }
                        } catch (Exception e) { }
                    }

                    // Check if we should retry
                    if (shouldRetry(responseCode, t) && currentRetryAttempt < MAX_RETRY_ATTEMPTS - 1) {
                        currentRetryAttempt++;
                        executorService.execute(() -> {
                            try {
                                Thread.sleep(currentRetryDelay);
                                currentRetryDelay *= 2; // Exponential backoff
                                connectWithRetry();
                            } catch (InterruptedException e) { }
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
    }

    /**
     * Handle Realtime API events
     */
    private void handleRealtimeEvent(JSONObject event) {
        try {
            String type = event.getString("type");

            switch (type) {
                case "session.created":
                    sendSessionUpdate();
                    break;

                case "session.updated":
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
                    break;

                case "conversation.item.created":
                    break;

                case "response.done":
                    handleResponseDone(event);
                    break;

                case "error":
                    handleError(event);
                    break;

                default:
                    // Unhandled event type ignored
            }
        } catch (Exception e) { }
    }

    /**
     * Handle audio delta events for speech output
     */
    private void handleAudioDelta(JSONObject event) throws JSONException {
        if (event.has("delta")) {
            byte[] audioData = Base64.decode(event.getString("delta"), Base64.DEFAULT);

            // Start audio playback if not already started
            if (!isPlayingAudio) {
                isPlayingAudio = true;
                isAssistantSpeaking = true; // gate microphone to prevent feedback
                conversationState = ConversationState.RESPONDING;
                startAudioPlayback();

                // Trigger gesture sequence when response audio starts
                triggerResponseGestures();
                // Ensure face visible and start mouth animation
                if (faceManager != null) {
                    faceManager.showCustomFace();
                    // Kick off lipsync scheduler
                    startLipsync();
                }
            }

            // Play audio immediately
            if (audioTrack != null && audioTrack.getState() == AudioTrack.STATE_INITIALIZED) {
                audioTrack.write(audioData, 0, audioData.length);
            }

            // Update lipsync amplitude (processed by scheduler)
            try { updateAmplitudeFromPcm(audioData); } catch (Exception ignored) {}
        }
    }

    /**
     * Handle audio done event
     */
    private void handleAudioDone(JSONObject event) throws JSONException {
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
                assistantTextBuffer.setLength(0);
                // Stop mouth animation and keep face visible
                if (faceManager != null) {
                    stopLipsync();
                    faceManager.showCustomFace();
                }
                cancelInProgress = false;
                mouthIsOn = false;
                lastMouthSpeed = -1L;
                accumulatedSilenceMs = 0L;
                lastMouthUpdateMs = 0L;
            } catch (InterruptedException e) {
            }
        });
    }

    // Public knobs to tune brevity
    public void setMaxResponseChars(int maxChars) {
        this.maxResponseChars = Math.max(40, maxChars);
    }

    public void setMaxSpeechMillis(int millis) {
        this.maxSpeechMillis = Math.max(1500, millis);
    }

    private void requestCancelCurrentResponse() {
        try {
            cancelInProgress = true;
            Map<String, Object> cancelEvent = new HashMap<>();
            cancelEvent.put("type", "response.cancel");
            sendEvent(cancelEvent);
            stopAudioPlayback();
            if (faceManager != null) faceManager.mouthOff();
            isAssistantSpeaking = false;
            conversationState = ConversationState.IDLE;
            mouthIsOn = false;
            lastMouthSpeed = -1L;
            accumulatedSilenceMs = 0L;
            lastMouthUpdateMs = 0L;
        } catch (Exception ignored) {}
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
        } catch (Exception e) {
        }
    }

    /**
     * Start audio playback
     */
    private void startAudioPlayback() {
        if (audioTrack != null && audioTrack.getState() == AudioTrack.STATE_INITIALIZED) {
            audioTrack.play();
        }
    }

    /**
     * Stop audio playback
     */
    private void stopAudioPlayback() {
        if (audioTrack != null && audioTrack.getState() == AudioTrack.STATE_INITIALIZED) {
            audioTrack.stop();
            audioTrack.flush();
        }
        isPlayingAudio = false;
    }

    // Compute peak amplitude from 16-bit PCM and drive mouth speed accordingly
    private void updateAmplitudeFromPcm(byte[] pcm16le) {
        if (pcm16le == null || pcm16le.length < 2) return;
        long now = System.currentTimeMillis();
        if (now - lastMouthUpdateMs < 30) return; // throttle amplitude computation (~33 Hz)
        lastMouthUpdateMs = now;

        int samples = pcm16le.length / 2;
        int peak = 0;
        for (int i = 0; i + 1 < pcm16le.length; i += 2) {
            short s = (short)(((pcm16le[i + 1] & 0xFF) << 8) | (pcm16le[i] & 0xFF));
            int abs = s < 0 ? -s : s;
            if (abs > peak) peak = abs;
        }
        // Normalize peak to [0,1]
        double norm = peak / 32767.0;

        // Estimate chunk duration and accumulate silence
        long chunkMs = (long)((samples * 1000.0) / OUTPUT_SAMPLE_RATE);
        if (norm < 0.008) {
            accumulatedSilenceMs += chunkMs;
        } else {
            accumulatedSilenceMs = 0L;
        }

        // Low-pass filter amplitude to smooth lipsync
        double alpha = 0.4; // smoothing factor
        latestAmplitudeNorm = alpha * norm + (1 - alpha) * latestAmplitudeNorm;
    }

    private void startLipsync() {
        stopLipsync();
        if (faceManager == null) return;
        lipsyncScheduler = new ScheduledThreadPoolExecutor(1);
        lipsyncScheduler.scheduleAtFixedRate(() -> {
            try {
                // If sustained silence, close mouth and idle
                if (accumulatedSilenceMs > 350) {
                    if (mouthIsOn) {
                        faceManager.mouthOff();
                        mouthIsOn = false;
                        lastMouthSpeed = -1L;
                    }
                    return;
                }

                // Map smoothed amplitude to mouth speed
                double norm = latestAmplitudeNorm;
                long speed;
                if (norm > 0.35) speed = 25L;
                else if (norm > 0.22) speed = 40L;
                else if (norm > 0.12) speed = 60L;
                else if (norm > 0.05) speed = 85L;
                else speed = 100L;

                if (!mouthIsOn) {
                    faceManager.mouthOn(speed);
                    mouthIsOn = true;
                    lastMouthSpeed = speed;
                } else if (Math.abs(speed - lastMouthSpeed) >= 15) {
                    faceManager.mouthOn(speed);
                    lastMouthSpeed = speed;
                }
            } catch (Exception ignored) {}
        }, 0, 90, TimeUnit.MILLISECONDS); // ~11 Hz updates keep IPC light
    }

    private void stopLipsync() {
        try { if (lipsyncScheduler != null) { lipsyncScheduler.shutdownNow(); lipsyncScheduler = null; } } catch (Exception ignored) {}
        try { if (mouthIsOn && faceManager != null) faceManager.mouthOff(); } catch (Exception ignored) {}
        mouthIsOn = false;
        lastMouthSpeed = -1L;
        latestAmplitudeNorm = 0.0;
        accumulatedSilenceMs = 0L;
        lastMouthUpdateMs = 0L;
    }

    /**
     * Trigger a random gesture during response
     */
    private void triggerResponseGestures() {
        if (robotAPI == null || !robotAPI.isKiWiServiceReady()) return;
        lastResponseStartMs = System.currentTimeMillis();

        java.util.List<String> chosen = chooseGesturesForResponse();
        if (chosen.isEmpty()) return;

        executorService.execute(() -> {
            long start = System.currentTimeMillis();
            for (int i = 0; i < chosen.size(); i++) {
                String gid = mapAnyToBA(chosen.get(i));
                if (gid == null) gid = chooseDefaultBA();
                try {
                    Log.i(TAG, gid + " start");
                    robotAPI.motionPlay(gid, false);
                    Thread.sleep(1200);
                    Log.i(TAG, gid + " success");
                } catch (Exception e) {
                    Log.e(TAG, gid + " failure: " + e.getMessage());
                }
            }
            long delay = start - lastResponseStartMs;
        });
    }

    private java.util.List<String> chooseGesturesForResponse() {
        java.util.List<String> result = new java.util.ArrayList<>();

        // 1) Prioritize explicit user command captured from last transcript
        String explicit = pendingExplicitGesture;
        if (explicit != null) {
            String m = mapExplicitToRobotId(explicit);
            if (m != null) {
                result.add(m);
            }
            pendingExplicitGesture = null; // consume once
        }

        // 2) Semantic candidates based on user transcript keywords (simple heuristic)
        java.util.List<String> semantic = semanticCandidatesFromText(lastUserTranscript);
        for (String id : semantic) {
            if (!containsOrRecent(result, id)) {
                result.add(id);
            }
            if (result.size() >= 2) break;
        }

        // 3) Variation/fallback pool
        String[] fallback = new String[] {
            prefer(BA_R_ARM_S_180, BA_R_ARM_R_180, BA_R_ARM_L_180),
            prefer(BA_R_ARM_R_180, BA_R_ARM_S_180, BA_R_ARM_L_180),
            prefer(BA_R_ARM_L_180, BA_R_ARM_S_180, BA_R_ARM_R_180)
        };
        int idx = 0;
        while (result.size() < 2 && idx < fallback.length) {
            String id = fallback[idx++];
            if (!containsOrRecent(result, id)) {
                result.add(id);
            }
        }

        // Track in history
        for (String id : result) {
            recentGestures.addLast(id);
            while (recentGestures.size() > GESTURE_HISTORY_SIZE) recentGestures.removeFirst();
        }
        return result;
    }

    private boolean containsOrRecent(java.util.List<String> list, String id) {
        if (list.contains(id)) return true;
        for (String r : recentGestures) {
            if (r.equals(id)) return true;
        }
        return false;
    }

    private String mapExplicitToRobotId(String name) {
        if (name == null) return null;
        switch (name) {
            case "raise_right_hand": return prefer(BA_R_ARM_R_180, BA_R_ARM_S_180, BA_R_ARM_L_180);
            case "raise_left_hand": return prefer(BA_R_ARM_L_180, BA_R_ARM_S_180, BA_R_ARM_R_180);
            case "raise_both_hands": return prefer(BA_R_ARM_S_180, BA_R_ARM_R_180, BA_R_ARM_L_180);
            default: return null;
        }
    }

    private java.util.List<String> semanticCandidatesFromText(String text) {
        // Restrict to BA arm motions only regardless of text
        java.util.List<String> out = new java.util.ArrayList<>();
        out.add(prefer(BA_R_ARM_S_180, BA_R_ARM_R_180, BA_R_ARM_L_180));
        out.add(prefer(BA_R_ARM_R_180, BA_R_ARM_S_180, BA_R_ARM_L_180));
        return out;
    }

    // Map any motion id or semantic label into one of the BA motions
    private String mapAnyToBA(String idOrName) {
        if (idOrName == null) return chooseDefaultBA();
        if (idOrName.equals(BA_R_ARM_S_180) || idOrName.equals(BA_R_ARM_L_180) || idOrName.equals(BA_R_ARM_R_180)) return idOrName;
        // Map common semantic labels to BA
        if ("raise_right_hand".equals(idOrName)) return prefer(BA_R_ARM_R_180, BA_R_ARM_S_180, BA_R_ARM_L_180);
        if ("raise_left_hand".equals(idOrName)) return prefer(BA_R_ARM_L_180, BA_R_ARM_S_180, BA_R_ARM_R_180);
        if ("hands_up".equals(idOrName) || "raise_both_hands".equals(idOrName)) return prefer(BA_R_ARM_S_180, BA_R_ARM_R_180, BA_R_ARM_L_180);
        // Fallback default
        return chooseDefaultBA();
    }

    private String chooseDefaultBA() {
        return prefer(BA_R_ARM_S_180, BA_R_ARM_R_180, BA_R_ARM_L_180);
    }

    private String prefer(String first, String second, String third) {
        if ((first.equals(BA_R_ARM_S_180) && baHasS) || (first.equals(BA_R_ARM_L_180) && baHasL) || (first.equals(BA_R_ARM_R_180) && baHasR)) return first;
        if ((second.equals(BA_R_ARM_S_180) && baHasS) || (second.equals(BA_R_ARM_L_180) && baHasL) || (second.equals(BA_R_ARM_R_180) && baHasR)) return second;
        return third; // fallback even if not probed
    }

    /**
     * Handle text delta events
     */
    private void handleTextDelta(JSONObject event) throws JSONException {
        if (event.has("delta")) {
            String textDelta = event.getString("delta");

            // Accumulate assistant output for language logging
            assistantTextBuffer.append(textDelta);

            // No hard cancel here; keep audio fluent. Brevity handled via prompt and post-turn.

            if (responseCallback != null) {
                responseCallback.onTextDelta(textDelta);
            }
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

            // Accumulate transcript
            transcriptBuffer.append(transcriptDelta);

            if (responseCallback != null) {
                responseCallback.onTextDelta(transcriptDelta);
            }
        }
    }

    /**
     * Handle audio transcript done event
     */
    private void handleAudioTranscriptDone(JSONObject event) throws JSONException {
        String fullTranscript = transcriptBuffer.toString();
        lastUserTranscript = fullTranscript;

        // Fresh implementation: robust JP explicit gesture parsing
        String explicit = parseExplicitGestureFromJapanese(fullTranscript);
        if (explicit != null) {
            pendingExplicitGesture = explicit;
        }

        // Don't use TTS - we're playing OpenAI's audio directly
        // Just clear the transcript buffer
        transcriptBuffer.setLength(0);
    }

    // Normalize Japanese string for regex matching: remove spaces/punct, convert Katakana->Hiragana
    private String normalizeJa(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            // Skip common spaces/punctuations
            if (Character.isWhitespace(c)) continue;
            if ("。、．，！!？?・〜~『』「」()（）[]【】,.!?\"'`.~".indexOf(c) >= 0) continue;
            // Katakana to Hiragana
            if (c >= '\u30A1' && c <= '\u30F6') {
                c = (char)(c - 0x60);
            }
            sb.append(c);
        }
        return sb.toString();
    }

    // Returns one of: raise_right_hand, raise_left_hand, raise_both_hands, hands_up, or null
    private String parseExplicitGestureFromJapanese(String transcript) {
        String t = normalizeJa(transcript);
        if (t.isEmpty()) return null;

        // Common verb variants
        String VERB = "(挙げ|上げ|あげ|持ち上げ|上に|上へ|あげろ|上げろ|挙げろ|上げなさい|あげなさい)";
        String R_HAND = "右(手|腕)";
        String L_HAND = "左(手|腕)";
        String BOTH = "(両手|両腕|両方の手|両方の腕|ばんざい|万歳)";
        String OPEN = "(広げ|ひろげ|開い|ひらい|ひらいて)"; // open arms variants

        // 1) Both hands / open-arms
        if (t.matches(".*" + BOTH + ".*" + VERB + ".*") || t.matches(".*" + BOTH + ".*") || t.matches(".*(手|腕).*両(手|腕).*(" + VERB + ").*" ) || t.matches(".*" + BOTH + ".*" + OPEN + ".*")) {
            return "raise_both_hands";
        }

        // 2) Right hand
        if (t.matches(".*" + R_HAND + ".*" + VERB + ".*")) {
            return "raise_right_hand";
        }

        // 3) Left hand
        if (t.matches(".*" + L_HAND + ".*" + VERB + ".*")) {
            return "raise_left_hand";
        }

        // 4) Generic hands up
        if (t.matches(".*(手|腕).*" + VERB + ".*")) {
            return "hands_up";
        }

        return null;
    }

    /**
     * Handle speech started event
     */
    private void handleSpeechStarted(JSONObject event) {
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
            return;
        }

        String callId = event.getString("call_id");
        String name = event.getString("name");
        String arguments = event.getString("arguments");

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
                }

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
                // Adapt limits based on last transcript
                applyDynamicResponseLimits(lastUserTranscript);
                sendEvent(responseEvent);

            } catch (Exception e) {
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
                } catch (Exception ignored) {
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

        if (responseCallback != null) {
            responseCallback.onError(message);
        }
    }

    /**
     * Play robot motion
     */
    private void playMotion(String motionName) {
        // Map any requested motion to BA arm motions only
        String robotMotion;
        if ("raise_right_hand".equals(motionName)) {
            robotMotion = prefer(BA_R_ARM_R_180, BA_R_ARM_S_180, BA_R_ARM_L_180);
        } else if ("raise_left_hand".equals(motionName)) {
            robotMotion = prefer(BA_R_ARM_L_180, BA_R_ARM_S_180, BA_R_ARM_R_180);
        } else if ("hands_up".equals(motionName) || "raise_both_hands".equals(motionName)) {
            robotMotion = prefer(BA_R_ARM_S_180, BA_R_ARM_R_180, BA_R_ARM_L_180);
        } else {
            robotMotion = chooseDefaultBA();
        }

        if (robotAPI != null && robotAPI.isKiWiServiceReady()) {
            try {
                Log.i(TAG, robotMotion + " start");
                // Use non-fade-in to avoid system face overlay persisting
                robotAPI.motionPlay(robotMotion, false);
                Log.i(TAG, robotMotion + " success");
            } catch (Exception e) {
                Log.e(TAG, robotMotion + " failure: " + e.getMessage());
            }
        }
    }

    /**
     * Set face expression
     */
    private void setFaceExpression(String expression) {
        if (faceManager == null) return;
        String normalized = expression == null ? "" : expression.trim().toLowerCase();
        if (normalized.equals("happy") || normalized.equals("very_happy")) {
            faceManager.showExpression("happy");
        } else if (normalized.equals("think") || normalized.equals("thinking")) {
            faceManager.showExpression("think");
        } else if (normalized.equals("sad") || normalized.equals("very_sad") || normalized.equals("angry") || normalized.equals("fear") || normalized.equals("grimace") || normalized.equals("disdain") || normalized.equals("curse")) {
            faceManager.showExpression("sad");
        } else {
            faceManager.showExpression("think");
        }
    }

    /**
     * Send text message (optional - mainly for voice-based interaction)
     */
    public void sendTextMessage(String text, ResponseCallback callback) {
        this.responseCallback = callback;

        try {
            // Adapt response limits to the user's request
            applyDynamicResponseLimits(text);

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

            webSocket.send(json);
        }
    }

    /**
     * Start audio capture from microphone
     */
    public void startVoiceInput() {
        if (isRecording) {
            return;
        }
        if (!isConnected) {
            return;
        }
        if (conversationState == ConversationState.RESPONDING) {
            return;
        }

        int bufferSize = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT);
        if (bufferSize == AudioRecord.ERROR || bufferSize == AudioRecord.ERROR_BAD_VALUE) {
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
                return;
            }

            // Enable audio processing/effects for echo cancellation
            try {
                if (audioManager != null) {
                    audioManager.setMode(AudioManager.MODE_IN_COMMUNICATION);
                    audioManager.setSpeakerphoneOn(true);
                }
                int sessionId = audioRecord.getAudioSessionId();
                if (AcousticEchoCanceler.isAvailable()) { echoCanceler = AcousticEchoCanceler.create(sessionId); if (echoCanceler != null) echoCanceler.setEnabled(true); }
                if (NoiseSuppressor.isAvailable()) { noiseSuppressor = NoiseSuppressor.create(sessionId); if (noiseSuppressor != null) noiseSuppressor.setEnabled(true); }
                if (AutomaticGainControl.isAvailable()) { automaticGainControl = AutomaticGainControl.create(sessionId); if (automaticGainControl != null) automaticGainControl.setEnabled(true); }
            } catch (Exception e) {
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
                                    } catch (Exception e) {
                                    }
                                });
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
                        break;
                    } catch (Exception e) {
                        break;
                    }
                }
            });

            recordingThread.start();

        } catch (SecurityException e) {
            if (responseCallback != null) {
                responseCallback.onError("Missing microphone permission");
            }
        } catch (Exception e) {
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
            try { recordingThread.join(1000); } catch (InterruptedException e) { }
            recordingThread = null;
        }
        if (audioRecord != null) {
            try { if (audioRecord.getState() == AudioRecord.STATE_INITIALIZED) { audioRecord.stop(); } audioRecord.release(); } catch (Exception e) { }
            audioRecord = null;
        }
        try {
            if (echoCanceler != null) { echoCanceler.setEnabled(false); echoCanceler.release(); echoCanceler = null; }
            if (noiseSuppressor != null) { noiseSuppressor.setEnabled(false); noiseSuppressor.release(); noiseSuppressor = null; }
            if (automaticGainControl != null) { automaticGainControl.setEnabled(false); automaticGainControl.release(); automaticGainControl = null; }
            if (audioManager != null) { audioManager.setMode(AudioManager.MODE_NORMAL); }
        } catch (Exception e) { }
        if (stopRequested || conversationState == ConversationState.STOPPED) {
            Map<String, Object> clearEvent = new HashMap<>();
            clearEvent.put("type", "input_audio_buffer.clear");
            sendEvent(clearEvent);
            conversationState = ConversationState.IDLE;
            return;
        }
        if (hasAudioSinceStart) {
            Map<String, Object> commitEvent = new HashMap<>();
            commitEvent.put("type", "input_audio_buffer.commit");
            sendEvent(commitEvent);
            executorService.execute(() -> {
                try { Thread.sleep(100); } catch (InterruptedException ignored) {}
                Map<String, Object> responseEvent = new HashMap<>();
                responseEvent.put("type", "response.create");
                applyDynamicResponseLimits(lastUserTranscript);
                sendEvent(responseEvent);
                conversationState = ConversationState.RESPONDING;
            });
        } else {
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
            try { robotAPI.stopTTS(); robotAPI.motionStop(true); } catch (Exception e) { }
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
     * Start a fresh conversation: clear server-side conversation and local buffers.
     * Use before starting a new mic session to avoid carrying over context.
     */
    public void startNewConversation() {
        // Stop any ongoing playback and input locally
        try { stopAudioPlayback(); } catch (Exception ignored) {}
        isAssistantSpeaking = false;
        cancelInProgress = false;
        conversationState = ConversationState.IDLE;

        // Clear server buffers and conversation (best-effort)
        Map<String, Object> cancel = new HashMap<>();
        cancel.put("type", "response.cancel");
        sendEvent(cancel);

        Map<String, Object> clearInput = new HashMap<>();
        clearInput.put("type", "input_audio_buffer.clear");
        sendEvent(clearInput);

        Map<String, Object> clearConv = new HashMap<>();
        clearConv.put("type", "conversation.clear");
        sendEvent(clearConv);

        // Reset local state
        try { transcriptBuffer.setLength(0); } catch (Exception ignored) {}
        try { assistantTextBuffer.setLength(0); } catch (Exception ignored) {}
        try { recentGestures.clear(); } catch (Exception ignored) {}
        pendingExplicitGesture = null;
        lastUserTranscript = "";
        lastResponseStartMs = 0L;

        // Reset lipsync state
        try {
            if (faceManager != null) {
                faceManager.mouthOff();
                faceManager.showCustomFace();
            }
        } catch (Exception ignored) {}
        mouthIsOn = false;
        lastMouthSpeed = -1L;
        accumulatedSilenceMs = 0L;
        lastMouthUpdateMs = 0L;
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
