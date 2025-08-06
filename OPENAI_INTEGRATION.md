# OpenAI Integration for Kebbi Robot

This document explains how to use the OpenAI integration with your Kebbi robot application.

## Setup

### 1. Get Your OpenAI API Key
1. Go to https://platform.openai.com/api-keys
2. Create a new API key
3. Copy the key (it starts with `sk-`)

### 2. Add Your API Key
Edit `OpenAIActivity.java` and replace the placeholder with your actual API key:
```java
private static final String OPENAI_API_KEY = "sk-YOUR-ACTUAL-API-KEY-HERE";
```

**Important**: Never commit your API key to version control!

## Features

### Emotion-Based Gestures
The robot automatically performs gestures based on the emotional context of the AI's response:

- **Happy**: Cheering motion
- **Sad**: Sad expression
- **Angry**: Angry pointing
- **Scared**: Scared gesture
- **Thinking**: Thinking pose
- **Greeting**: Handshake
- **Goodbye**: Wave goodbye

### Action-Based Gestures
The robot also performs actions mentioned in the conversation:

- **Read**: Reading motion
- **Dance**: Dancing
- **Drink**: Drinking tea
- **Eat**: Eating motion
- **Listen**: Listening gesture
- **Look**: Turn head to look
- **Clap**: Clapping
- **Wave**: Waving

## Usage

### From MainActivity
1. Launch the app on your Kebbi robot
2. Click the "OpenAI Assistant" button
3. Type your message and press Send
4. The robot will:
   - Show thinking animation
   - Respond with appropriate emotion
   - Speak the response using TTS
   - Perform relevant gestures

### Example Conversations

Try these messages to see different emotions and actions:

1. **Happy Response**: "Tell me something that will make me smile!"
2. **Sad Response**: "I lost my favorite toy today"
3. **Thinking**: "What's the meaning of life?"
4. **Action**: "Can you dance for me?"
5. **Combined**: "I'm feeling sad, can you read me a happy story?"

### Code Integration

To use OpenAI in your own activities:

```java
// Initialize the helper
OpenAIRobotHelper openAIHelper = new OpenAIRobotHelper(OPENAI_API_KEY, mRobot);

// Send a message
openAIHelper.sendMessageAndAnimate(userMessage, new OpenAIRobotHelper.ResponseCallback() {
    @Override
    public void onResponse(String response) {
        // Handle the response
        // The robot will automatically play appropriate gestures
    }
    
    @Override
    public void onError(String error) {
        // Handle errors
    }
});
```

## Customization

### Adding New Emotions
Edit `OpenAIRobotHelper.java` in `initializeEmotionMappings()`:
```java
emotionMotions.put("excited", "888_ML_Happidance_16");
```

### Adding New Actions
Edit `OpenAIRobotHelper.java` in `initializeActionMappings()`:
```java
actionMotions.put("jump", "888_ML_Jump_Motion");
```

### Changing AI Behavior
Modify the system prompt in `sendMessageAndAnimate()`:
```java
systemMessage.put("content", "You are a helpful teacher robot...");
```

## API Usage and Costs

- The integration uses GPT-4o-mini model (cost-effective)
- Each message uses approximately 150-200 tokens
- Monitor your usage at https://platform.openai.com/usage
- Set usage limits in your OpenAI account to control costs

## Troubleshooting

### "HTTP error: 401"
- Check that your API key is correct
- Ensure your API key has not expired

### "HTTP error: 429"
- You've hit the rate limit
- Wait a moment and try again
- Consider upgrading your OpenAI plan

### Robot doesn't move
- Check that SDK is ready (status shows "Robot ready!")
- Verify motion names match available motions
- Check robot battery level

### No TTS output
- Ensure robot volume is not muted
- Check that mRobot.isKiWiServiceReady() returns true

## Security Notes

1. **Never hardcode API keys in production apps**
2. Consider using a backend server to proxy OpenAI requests
3. Implement user authentication if deploying publicly
4. Monitor API usage to prevent abuse

## Next Steps

1. Implement conversation history for context
2. Add voice input using robot's speech recognition
3. Create custom prompts for different robot personalities
4. Integrate with robot's face tracking for eye contact
5. Add support for multi-turn conversations