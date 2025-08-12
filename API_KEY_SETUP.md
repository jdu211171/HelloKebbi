# OpenAI API Key Setup

## How to add your OpenAI API key

1. Open `app/build.gradle`

2. Find the line with `buildConfigField` in the `defaultConfig` section:
   ```gradle
   buildConfigField "String", "OPENAI_API_KEY", "\"YOUR_OPENAI_API_KEY_HERE\""
   ```

3. Replace `YOUR_OPENAI_API_KEY_HERE` with your actual OpenAI API key

4. Sync Gradle and rebuild the project

## Security Note

The API key is now stored in BuildConfig instead of being hardcoded in the Java files. This is more secure as it:
- Allows different keys for different build variants
- Can be easily excluded from version control
- Follows Android best practices for storing sensitive data

For production apps, consider using environment variables or a separate properties file that's excluded from version control.