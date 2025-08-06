package com.example.hellokebbi;

import android.util.Log;

import android.content.Context;
import com.nuwarobotics.service.agent.NuwaRobotAPI;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Helper class that integrates OpenAI API with Nuwa Robot gestures
 */
public class OpenAIRobotHelper {
    private static final String TAG = "OpenAIRobotHelper";
    private static final String OPENAI_API_URL = "https://api.openai.com/v1/chat/completions";
    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");
    
    private final String apiKey;
    private final NuwaRobotAPI robotAPI;
    private final OkHttpClient httpClient;
    private final ExecutorService executorService;
    private final FaceExpressionManager faceManager;
    
    // Emotion to motion mapping
    private final Map<String, String> emotionMotions = new HashMap<>();
    
    // Keyword to motion mapping for actions
    private final Map<String, String> actionMotions = new HashMap<>();
    
    // Emotion to face expression mapping
    private final Map<String, String> emotionFaces = new HashMap<>();
    
    /**
     * Initialize the helper with API key
     * @param context The Android context
     * @param apiKey Your OpenAI API key
     * @param robotAPI The Nuwa Robot API instance
     */
    public OpenAIRobotHelper(Context context, String apiKey, NuwaRobotAPI robotAPI) {
        this.apiKey = apiKey;
        this.robotAPI = robotAPI;
        this.httpClient = new OkHttpClient();
        this.executorService = Executors.newSingleThreadExecutor();
        this.faceManager = new FaceExpressionManager(context, robotAPI);
        
        // Initialize emotion mappings
        initializeEmotionMappings();
        
        // Initialize action mappings
        initializeActionMappings();
        
        // Initialize face emotion mappings
        initializeFaceEmotionMappings();
    }
    
    private void initializeEmotionMappings() {
        // Happy emotions
        emotionMotions.put("happy", "joyH_Cheer");
        emotionMotions.put("excited", "888_ML_Happidance_16");
        emotionMotions.put("cheerful", "888_ML_Oldmancheer_10");
        
        // Sad emotions
        emotionMotions.put("sad", "001_S2_Sad");
        emotionMotions.put("crying", "888_ML_Crycry_01");
        emotionMotions.put("disappointed", "888_ML_Popocryyy_19");
        
        // Angry emotions
        emotionMotions.put("angry", "888_ML_Angrypoint_11");
        emotionMotions.put("frustrated", "000_J3_MonkeyYellS");
        
        // Fear emotions
        emotionMotions.put("scared", "888_ML_Scared2_19");
        emotionMotions.put("afraid", "666_EM_Fear01");
        emotionMotions.put("worried", "YM_Bodyguard_0219_n_scared_055");
        
        // Thinking/Neutral
        emotionMotions.put("thinking", "888_ML_Thinksol_21");
        emotionMotions.put("confused", "888_ML_MakeMind_17");
        emotionMotions.put("neutral", "888_ML_Nod_21");
        
        // Social gestures
        emotionMotions.put("greeting", "888_ML_Lhandshake_08");
        emotionMotions.put("goodbye", "666_RE_Bye");
        emotionMotions.put("welcome", "888_ML_Openarm_11");
        emotionMotions.put("bow", "666_RE_Bow");
    }
    
    private void initializeActionMappings() {
        // Common actions
        actionMotions.put("read", "666_LE_Read");
        actionMotions.put("drink", "888_ML_Drinktea_04");
        actionMotions.put("dance", "666_PE_Dance02");
        actionMotions.put("photo", "667_P4_TakePhoto");
        actionMotions.put("listen", "666_LE_ListenSong");
        actionMotions.put("look", "666_BA_TurnHead");
        actionMotions.put("give", "666_RE_GiveHand");
        actionMotions.put("eat", "888_ML_Eat_08");
        actionMotions.put("clap", "888_ML_Tinyclap_25");
        actionMotions.put("wave", "888_ML_Crazywavehi_03");
    }
    
    private void initializeFaceEmotionMappings() {
        // Map emotions to face expressions
        emotionFaces.put("happy", "happy");
        emotionFaces.put("excited", "very_happy");
        emotionFaces.put("cheerful", "laugh");
        emotionFaces.put("sad", "sad");
        emotionFaces.put("crying", "very_sad");
        emotionFaces.put("disappointed", "sad");
        emotionFaces.put("angry", "angry");
        emotionFaces.put("frustrated", "grimace");
        emotionFaces.put("scared", "fear");
        emotionFaces.put("afraid", "fear");
        emotionFaces.put("worried", "shy");
        emotionFaces.put("thinking", "think");
        emotionFaces.put("confused", "think");
        emotionFaces.put("neutral", "show_face");
        emotionFaces.put("greeting", "happy");
        emotionFaces.put("goodbye", "sad");
        emotionFaces.put("welcome", "very_happy");
        emotionFaces.put("bow", "shy");
    }
    
    /**
     * Send a message to OpenAI and play appropriate robot motion based on response
     * @param userMessage The user's message
     * @param callback Callback for the AI response
     */
    public void sendMessageAndAnimate(String userMessage, final ResponseCallback callback) {
        executorService.execute(() -> {
            try {
                // Create request body
                JSONObject requestJson = new JSONObject();
                requestJson.put("model", "gpt-4o-mini");
                requestJson.put("temperature", 0.7);
                requestJson.put("max_tokens", 150);
                
                // Create messages array
                JSONArray messages = new JSONArray();
                
                // System message
                JSONObject systemMessage = new JSONObject();
                systemMessage.put("role", "system");
                systemMessage.put("content", "You are a friendly robot assistant. Include an emotion tag at the end of your response in brackets like [happy], [sad], [thinking], etc. Available emotions: " 
                    + String.join(", ", emotionMotions.keySet()));
                messages.put(systemMessage);
                
                // User message
                JSONObject userMsg = new JSONObject();
                userMsg.put("role", "user");
                userMsg.put("content", userMessage);
                messages.put(userMsg);
                
                requestJson.put("messages", messages);
                
                // Create HTTP request
                RequestBody body = RequestBody.create(requestJson.toString(), JSON);
                Request request = new Request.Builder()
                    .url(OPENAI_API_URL)
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .post(body)
                    .build();
                
                // Execute request
                try (Response response = httpClient.newCall(request).execute()) {
                    if (response.isSuccessful() && response.body() != null) {
                        String responseBody = response.body().string();
                        JSONObject jsonResponse = new JSONObject(responseBody);
                        
                        // Extract the AI's response
                        JSONArray choices = jsonResponse.getJSONArray("choices");
                        if (choices.length() > 0) {
                            JSONObject choice = choices.getJSONObject(0);
                            JSONObject message = choice.getJSONObject("message");
                            String responseText = message.getString("content");
                            
                            // Extract emotion and clean response
                            String emotion = extractEmotion(responseText);
                            String cleanResponse = responseText.replaceAll("\\[\\w+\\]", "").trim();
                            
                            // Play appropriate motion
                            playEmotionMotion(emotion);
                            
                            // Check for action keywords
                            String action = extractAction(cleanResponse);
                            if (action != null && !action.equals(emotion)) {
                                // Schedule action motion after emotion
                                scheduleActionMotion(action, 3000); // 3 second delay
                            }
                            
                            // Return clean response
                            if (callback != null) {
                                callback.onResponse(cleanResponse);
                            }
                        } else {
                            if (callback != null) {
                                callback.onError("No response from AI");
                            }
                        }
                    } else {
                        String error = "HTTP error: " + response.code();
                        if (response.body() != null) {
                            error += " - " + response.body().string();
                        }
                        Log.e(TAG, error);
                        if (callback != null) {
                            callback.onError(error);
                        }
                    }
                }
                
            } catch (Exception e) {
                Log.e(TAG, "Error calling OpenAI API", e);
                if (callback != null) {
                    callback.onError("Error: " + e.getMessage());
                }
            }
        });
    }
    
    /**
     * Extract emotion tag from response
     */
    private String extractEmotion(String response) {
        int start = response.lastIndexOf("[");
        int end = response.lastIndexOf("]");
        
        if (start != -1 && end != -1 && end > start) {
            String emotion = response.substring(start + 1, end).toLowerCase();
            if (emotionMotions.containsKey(emotion)) {
                return emotion;
            }
        }
        
        // Default to neutral if no emotion found
        return "neutral";
    }
    
    /**
     * Extract action keywords from response
     */
    private String extractAction(String response) {
        String lowerResponse = response.toLowerCase();
        
        for (String action : actionMotions.keySet()) {
            if (lowerResponse.contains(action)) {
                return action;
            }
        }
        
        return null;
    }
    
    /**
     * Play motion based on emotion
     */
    private void playEmotionMotion(String emotion) {
        // Play face expression first
        String faceExpression = emotionFaces.get(emotion);
        if (faceExpression != null && faceManager != null) {
            faceManager.showExpression(faceExpression);
            Log.d(TAG, "Playing face expression: " + emotion + " -> " + faceExpression);
        }
        
        // Then play body motion
        String motion = emotionMotions.get(emotion);
        if (motion != null && robotAPI != null && robotAPI.isKiWiServiceReady()) {
            try {
                // Small delay to let face expression start
                Thread.sleep(500);
                robotAPI.motionPlay(motion, true);
                Log.d(TAG, "Playing emotion motion: " + emotion + " -> " + motion);
            } catch (Exception e) {
                Log.e(TAG, "Error playing motion", e);
            }
        }
    }
    
    /**
     * Schedule an action motion after delay
     */
    private void scheduleActionMotion(String action, long delayMs) {
        executorService.execute(() -> {
            try {
                Thread.sleep(delayMs);
                String motion = actionMotions.get(action);
                if (motion != null && robotAPI != null && robotAPI.isKiWiServiceReady()) {
                    robotAPI.motionPlay(motion, true);
                    Log.d(TAG, "Playing action motion: " + action + " -> " + motion);
                }
            } catch (Exception e) {
                Log.e(TAG, "Error scheduling action motion", e);
            }
        });
    }
    
    /**
     * Clean up resources
     */
    public void shutdown() {
        executorService.shutdown();
    }
    
    /**
     * Callback interface for AI responses
     */
    public interface ResponseCallback {
        void onResponse(String response);
        void onError(String error);
    }
}