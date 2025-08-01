package com.example.hellokebbi;

import androidx.appcompat.app.AppCompatActivity;
import android.os.Bundle;
import android.widget.Toast;
import com.nuwarobotics.service.IClientId;
import com.nuwarobotics.service.agent.NuwaRobotAPI;

public class MainActivity extends AppCompatActivity {
    
    private NuwaRobotAPI mRobot;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        
        // Initialize Nuwa Robot API
        try {
            String your_app_package_name = getPackageName();
            IClientId id = new IClientId(your_app_package_name);
            mRobot = new NuwaRobotAPI(this, id);
            
            Toast.makeText(this, "Nuwa SDK Initialized", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, "Failed to initialize Nuwa SDK: " + e.getMessage(), Toast.LENGTH_LONG).show();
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