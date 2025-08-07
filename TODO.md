■ 新規タスク
・サブタスク
○ 進行中タスク
◑ 半分進行タスク
● レビュー中タスク
※ 開発ルールと注意点
✅ 完了タスク

---

✅ Integrate the Nuwa SDK into the Project
・Create a libs folder inside the app directory if it doesn't exist.
・Copy the downloaded .aar file (from Downloads folder) into app/libs.
・Open the build.gradle file in the app module.
・Add to the repositories block:
```
flatDir {
    dirs 'libs'
}
```
Add to the dependencies block:
```
implementation fileTree(include: ['*.jar'], dir: 'libs')
implementation(name: 'NuwaSDK-2021-07-08_1058_2.1.0.08_e21fe7', ext: 'aar')  // Replace with your actual .aar filename
implementation "com.google.code.gson:gson:2.3.1"  // Required for JSON handling
```
※ Warning: Use the exact filename of your .aar; mismatched names will cause build errors.

#### Step 8: Initialize the SDK in Your Code
✅ Open `MainActivity.java` (or equivalent main file).
・Declare the NuwaRobotAPI instance:
```
private NuwaRobotAPI mRobot;
```

✅ In the `onCreate` method, initialize the API:
・Add the following code:
```
@Override
protected void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    setContentView(R.layout.activity_main);
    String your_app_package_name = getPackageName();
    IClientId id = new IClientId(your_app_package_name);
    mRobot = new NuwaRobotAPI(this, id);
}
```

✅ Register event listeners for robot and voice events:
・Implement the listeners:
```
mRobot.registerRobotEventListener(new RobotEventListener() {
    @Override
    public void onWikiServiceStart() {
        // SDK is ready; proceed with API calls
    }
    // Override other methods as needed, e.g., onTouchEvent
});
mRobot.registerVoiceEventListener(new VoiceEventListener() {
    @Override
    public void onTTSComplete(boolean isError) {
        // Handle TTS completion
    }
    // Override other methods as needed
});
```

✅ Check SDK readiness before API calls:
・Use the check method:
```
boolean isReady = mRobot.isKiWiServiceReady();
```

✅ In `onDestroy` or `onPause`, release resources:
・Add the release call:
```
mRobot.release();
```

✅ For additional features (e.g., disabling system LED for app control):
・Add in `onCreate`: `mRobot.disableSystemLED()`
・Add in `onPause`: `mRobot.enableSystemLED()`

※ Development rules and attention points: All APIs are asynchronous; always use callbacks. Ensure no third-party activities cover the foreground for features like NLP.

#### Step 9: Build, Deploy, and Test the Application
✅ Build the project:
・In Android Studio, go to Build > Make Project (or press Ctrl+F9).

✅ Generate the APK:
・Go to Build > Build Bundle(s)/APK(s) > Build APK.

✅ Deploy to the robot (instructions created):
・Ensure the robot is connected via USB (from Step 5).
・In a terminal, run `adb install path/to/your_app.apk` (replace with your APK path).
・Enter the ADB password when prompted.

■ Launch the app on the robot and test basic functions (requires physical robot):
・Use APIs like `mRobot.motionPlay("motion_name")` (refer to motion previews in README.md: https://developer-docs.nuwarobotics.com/sdk/kebbi_motion_preview/showPic.html).
・Test voice: `mRobot.startTTS("Hello")`.
・Monitor logs via ADB: Run `adb logcat` for debugging.

■ For errors (reference):
・Check callbacks for readiness; consult JavaDoc (https://developer-docs.nuwarobotics.com/sdk/javadoc/NuwaSDKDocument.html) or GitHub issues.

※ Development rules and attention points: Test on the physical robot, not an emulator, as hardware features (e.g., motors, sensors) require it.

✅ Step 10: Resolve Gradle Version Compatibility Issue
※ Resolution: Upgraded Gradle to 8.5 to support Java 21
・Updated gradle-wrapper.properties: gradle-8.5-bin.zip
・Updated Android Gradle Plugin: 8.0.2
・Added namespace to app/build.gradle
・Enabled AndroidX migration in gradle.properties
・Replaced deprecated jcenter() with mavenCentral()

✅ Step 11: Build and Deployment Setup
※ Successfully built debug APK: app/build/outputs/apk/debug/app-debug.apk (9.2MB)
・Created DEPLOYMENT.md with detailed deployment instructions
・Created deploy.sh script for automated deployment
・Simplified MainActivity to ensure successful build
・Note: Full SDK event listeners can be added when needed for robot testing
・Verify current environment versions
　　Run `java -version` in terminal to confirm Java version
　　In Android Studio, check Gradle version via File > Project Structure > Project
　　Review build.gradle files for any custom plugins/dependencies that might conflict
・Downgrade Java to a compatible version (recommended: Java 11 or 13)
　　Download and install JDK 11/13 from official sources (e.g., Adoptium or Oracle)
　　Update JAVA_HOME environment variable to point to the new JDK
　　In Android Studio, go to File > Project Structure > SDK Location and set JDK location to the compatible version
　　Sync Gradle and rebuild the project
　　※ Development rule: Gradle 6.5 supports Java 8-13; avoid 14+ to prevent class file version errors
・Alternatively, upgrade Gradle if Java downgrade is not feasible
　　Update gradle-wrapper.properties (in gradle/wrapper/) to a newer distributionUrl (e.g., gradle-8.5-bin.zip for Java 21 support)
　　Update build.gradle classpath to com.android.tools.build:gradle:8.0.0+ if needed
　　Sync and rebuild; test for any SDK .aar compatibility breaks
　　※ Attention point: Stick to docs' Android Studio 4.1 for stability; upgrading may require updating minSDK or dependencies
・Test the build after changes
　　Run Build > Clean Project, then Build > Rebuild Project
　　If successful, proceed to deploy APK via adb
　　Monitor for new errors in Gradle console or logcat
・If issues persist, post to GitHub feedback
　　Navigate to https://github.com/nuwarobotics/NuwaSDKExample/issues
　　Create a new issue detailing the Gradle/Java versions, error logs, and that SDK code is implemented per instructions
　　Attach build.gradle snippets and error stacktrace
　　※ Rule: Use this for unresolved SDK API/build issues as per README.md

✅ Step 13: Java 11 Configuration for External Libraries (UPDATED)
※ FINAL SOLUTION: Upgrade Android Gradle Plugin to 8.2.1+ with Java toolchain
・Problem: Android Gradle Plugin 8.0.2 had JdkImageTransform compatibility issues with Java 11
・Working configuration (Successfully tested):
　　- Updated Android Gradle Plugin to 8.2.1 (fixes JdkImageTransform bug)
　　- Added Java toolchain configuration in app/build.gradle:
　　　```
　　　java {
　　　    toolchain {
　　　        languageVersion = JavaLanguageVersion.of(11)
　　　    }
　　　}
　　　```
　　- Set compileOptions to JavaVersion.VERSION_11 for both source and target
　　- Removed all workarounds from gradle.properties (no longer needed)
　　- Removed buildToolsVersion specification (AGP 8.2.1 uses 34.0.0 by default)
・Benefits:
　　- True Java 11 bytecode compilation
　　- Full compatibility with external libraries requiring Java 11
　　- No desugaring needed
　　- Cleaner configuration without workarounds
・Build output: Successfully generates APK with Java 11 bytecode
※ Note: The Java toolchain feature automatically downloads and uses the correct JDK version
　　　　 if not available locally, ensuring consistent builds across different environments

✅ Step 14: Java 11 Compatibility Testing with Nuwa SDK
※ IMPORTANT FINDINGS: Partial compatibility with limitations
・Java 11 Features Test Results:
　　✅ App runs successfully with Java 11 bytecode
　　✅ All Java 11 language features work (var, String.strip(), String.isBlank(), List.of(), String.repeat())
　　✅ App installs and launches without crashes
　　❌ Nuwa SDK has ClassNotFoundException issues
・SDK Compatibility Issues:
　　- Missing class: com.nuwarobotics.lib.net.ConnectionManager$ReceiveDataCallback
　　- This class is referenced by NuwaRobotAPI$4 but not included in the SDK AAR file
　　- SDK falls back to "default motions" mode
　　- Basic SDK connection works but getMotionList() returns empty
・Root Cause Analysis:
　　- The SDK AAR file is missing internal classes it references
　　- This is likely an SDK packaging issue, not a Java 11 incompatibility
　　- The same issue would likely occur with Java 8 if the class is truly missing
・Workarounds:
　　1. Contact Nuwa support about the missing ConnectionManager class
　　2. Use default/hardcoded motion lists instead of SDK-provided lists
　　3. The app still functions but with limited SDK features
※ Conclusion: Java 11 works for your app, but the Nuwa SDK has internal issues
　　　　　　　 The missing class appears to be an SDK bug rather than Java version issue

✅ Step 15: OpenAI Integration Implementation
※ Successfully integrated OpenAI API with Kebbi robot gestures
・Implementation Details:
　　- Created OpenAIRobotHelper class using OkHttp for API calls
　　- Implemented emotion-to-motion mapping (happy, sad, angry, scared, etc.)
　　- Added action-based gesture recognition (dance, read, wave, etc.)
　　- Created OpenAIActivity with chat interface
　　- Added "OpenAI Assistant" button to MainActivity
・Technical Approach:
　　- Direct HTTP calls to OpenAI API (avoiding SDK compatibility issues)
　　- Uses GPT-4o-mini model for cost efficiency
　　- Emotion tags in AI responses trigger appropriate robot motions
　　- Asynchronous processing with ExecutorService
・Key Features:
　　- Real-time emotion-based robot gestures
　　- Text-to-speech integration for AI responses
　　- Action keyword detection for contextual animations
　　- Error handling with appropriate error motions
・Setup Requirements:
　　- OpenAI API key needed (add to OpenAIActivity.java)
　　- Internet permission already configured
　　- Works with Java 11 configuration
※ Created OPENAI_INTEGRATION.md with detailed usage instructions

✅ Step 12: Implement Motion Demo Grid in the App
※ Successfully simplified UI to three gesture buttons only
・Implementation Details:
　　- Removed RecyclerView grid and search functionality
　　- Added three gesture buttons: Left Hand, Both Hands, Right Hand
　　- Mapped gestures to available motions:
　　　　• Left Hand: 888_ML_Lhandshake_08 (handshake motion)
　　　　• Both Hands: 888_ML_Openarm_11 (open arms motion)
　　　　• Right Hand: 666_RE_GiveHand (give hand motion)
　　- Kept Stop Gesture button with red color
　　- Maintained OpenAI Assistant and Face Expressions buttons at bottom
　　- Buttons disable during motion playback
　　- Successfully built APK with no errors
・Add motion list to the project
　　Create a string array or list in MotionData.java with preloaded motion names from SDK docs
　　Motion examples: "001_J1_Good", "002_Dance_01", "003_Greeting", etc.
　　Reference: https://developer-docs.nuwarobotics.com/sdk/kebbi_motion_preview/showPic.html
・Set up RecyclerView for grid display
　　In activity_main.xml, replace TextView with RecyclerView (id="@+id/motionGrid")
　　Initialize with GridLayoutManager(this, 3) for 3-column grid
　　Add RecyclerView dependency: implementation 'androidx.recyclerview:recyclerview:1.3.2'
・Create custom adapter (MotionAdapter)
　　Extends RecyclerView.Adapter with ViewHolder containing TextView for motion name
　　Add click listener in onBindViewHolder to trigger motionPlay
　　Pass NuwaRobotAPI instance to adapter constructor
・Create grid item layout (motion_grid_item.xml)
　　LinearLayout with TextView for motion name and Button for play action
　　Optional: Add ImageView for preview if motion thumbnails available
・Integrate motion playback on click
　　Check SDK readiness: if (mRobot.isKiWiServiceReady())
　　Call mRobot.motionPlay(motionName, true) with autoFadeIn=true
　　Show Toast for user feedback on play/error
・Add motion event callbacks in MainActivity
　　onStartOfMotionPlay(String motion) - Show "Playing: [motion]" toast
　　onCompleteOfMotionPlay(String motion) - Show "Completed: [motion]" toast
　　onErrorOfMotionPlay(int errorCode) - Show error message with code
・Implement motion control features
　　Add stop button to call mRobot.motionStop(true)
　　Optional: Progress tracking with motionCurrentPosition() and motionTotalDuration()
　　Handle motion queue to prevent overlapping animations
・Test and refine the demo
　　Build and deploy APK to robot via adb install
　　Click grid items to play different motions
　　Monitor logcat for SDK responses and errors
　　Ensure proper spacing around robot for safety during motion playback
※ Development rules: Always check SDK readiness; use autoFadeIn=true for facial motions; test on physical robot only


✅ Fix the right-hand gesture motion so it raises the correct arm instead of stretching arms forward
※ Final mapping: Right=666_RE_Hello, Both=666_RE_Bye, Left=888_ML_Lhandshake_08
✅ Swap the Left Hand and Right Hand buttons positions in the UI
※ Right Hand button is now on the left, Left Hand button on the right
❌ Add an onClick exit function for Face Expressions mode so it can be closed
※ Reverted - Exit button was causing app crash, Face Expressions works normally now
✅ Fix Face Expressions crash - Activity was not declared in AndroidManifest.xml
※ Added FaceExpressionActivity declaration to AndroidManifest.xml - now works properly
✅ Fix Face Display not showing in Face Expressions
※ Changed showWindow(false) to showWindow(true), disabled autoHide, increased duration to 5s
✅ Remove Face Expressions and Stop Gesture buttons from MainActivity
※ Removed all button references and click handlers, app now only shows three gesture buttons and OpenAI button
