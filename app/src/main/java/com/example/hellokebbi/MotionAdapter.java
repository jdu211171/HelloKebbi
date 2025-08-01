package com.example.hellokebbi;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.nuwarobotics.service.agent.NuwaRobotAPI;

import java.util.List;

/**
 * RecyclerView adapter for displaying Kebbi robot motions in a grid
 */
public class MotionAdapter extends RecyclerView.Adapter<MotionAdapter.MotionViewHolder> {
    
    private Context context;
    private NuwaRobotAPI mRobot;
    private String currentlyPlayingMotion = null;
    private String lastAttemptedMotion = null;
    private List<String> motionList = null;
    private boolean useCustomList = false;
    
    /**
     * Constructor with default motions
     * @param context Activity context
     * @param robot NuwaRobotAPI instance for motion control
     */
    public MotionAdapter(Context context, NuwaRobotAPI robot) {
        this.context = context;
        this.mRobot = robot;
        this.useCustomList = false;
    }
    
    /**
     * Constructor with custom motion list
     * @param context Activity context
     * @param robot NuwaRobotAPI instance for motion control
     * @param motionList List of motion names from robot
     */
    public MotionAdapter(Context context, NuwaRobotAPI robot, List<String> motionList) {
        this.context = context;
        this.mRobot = robot;
        this.motionList = motionList;
        this.useCustomList = true;
    }
    
    @NonNull
    @Override
    public MotionViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.motion_grid_item, parent, false);
        return new MotionViewHolder(view);
    }
    
    @Override
    public void onBindViewHolder(@NonNull MotionViewHolder holder, int position) {
        String motionName;
        String motionDescription;
        
        if (useCustomList && motionList != null) {
            // Use motion from robot's motion list
            motionName = motionList.get(position);
            // Show index and formatted description
            motionDescription = "Motion " + (position + 1) + " / " + motionList.size() + "\n" +
                               formatMotionDescription(motionName);
        } else {
            // Use default motions from MotionData
            motionName = MotionData.getMotionName(position);
            motionDescription = MotionData.getMotionDescription(position);
        }
        
        holder.motionName.setText(motionName);
        holder.motionDescription.setText(motionDescription);
        
        // Set click listener for play button
        holder.playButton.setOnClickListener(v -> {
            playMotion(motionName, position);
        });
        
        // Update button state based on currently playing motion
        if (motionName.equals(currentlyPlayingMotion)) {
            holder.playButton.setText("Playing...");
            holder.playButton.setEnabled(false);
        } else {
            holder.playButton.setText("Play");
            holder.playButton.setEnabled(true);
        }
    }
    
    @Override
    public int getItemCount() {
        if (useCustomList && motionList != null) {
            return motionList.size();
        }
        return MotionData.getMotionCount();
    }
    
    /**
     * Play the specified motion
     * @param motionName Name of the motion to play
     * @param position Position in the list
     */
    private void playMotion(String motionName, int position) {
        if (mRobot == null) {
            Toast.makeText(context, "Robot API not initialized", Toast.LENGTH_SHORT).show();
            return;
        }
        
        if (!mRobot.isKiWiServiceReady()) {
            Toast.makeText(context, "Robot service not ready", Toast.LENGTH_SHORT).show();
            return;
        }
        
        try {
            // Track last attempted motion for debugging
            lastAttemptedMotion = motionName;
            
            // Log comprehensive debug info
            android.util.Log.d("MotionAdapter", "=== Motion Play Debug ===");
            android.util.Log.d("MotionAdapter", "Motion name: " + motionName);
            android.util.Log.d("MotionAdapter", "SDK ready: " + mRobot.isKiWiServiceReady());
            android.util.Log.d("MotionAdapter", "Position: " + position);
            
            // Stop any currently playing motion
            if (currentlyPlayingMotion != null) {
                android.util.Log.d("MotionAdapter", "Stopping current motion: " + currentlyPlayingMotion);
                mRobot.motionStop(true);
                Thread.sleep(100); // Small delay to ensure stop completes
            }
            
            // Play the new motion with autoFadeIn enabled for facial animations
            android.util.Log.d("MotionAdapter", "Calling motionPlay with: " + motionName);
            mRobot.motionPlay(motionName, true);
            
            // Update currently playing motion
            currentlyPlayingMotion = motionName;
            notifyDataSetChanged(); // Refresh all items to update button states
            
            String description = MotionData.getMotionDescription(position);
            Toast.makeText(context, "Playing: " + description + " (" + motionName + ")", 
                         Toast.LENGTH_SHORT).show();
                         
        } catch (Exception e) {
            android.util.Log.e("MotionAdapter", "Exception in playMotion: " + e.getClass().getName());
            android.util.Log.e("MotionAdapter", "Exception message: " + e.getMessage());
            android.util.Log.e("MotionAdapter", "Motion that failed: " + motionName, e);
            
            Toast.makeText(context, "Error playing " + motionName + ": " + e.getMessage(), 
                         Toast.LENGTH_LONG).show();
            // Reset state on error
            currentlyPlayingMotion = null;
            notifyDataSetChanged();
        }
    }
    
    /**
     * Stop all motions and reset button states
     */
    public void stopAllMotions() {
        if (mRobot != null && mRobot.isKiWiServiceReady()) {
            try {
                mRobot.motionStop(true);
                currentlyPlayingMotion = null;
                notifyDataSetChanged(); // Refresh all items
                Toast.makeText(context, "All motions stopped", Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(context, "Error stopping motions: " + e.getMessage(), 
                             Toast.LENGTH_LONG).show();
            }
        }
    }
    
    /**
     * Called when a motion completes playing
     * @param motionName Name of the completed motion
     */
    public void onMotionComplete(String motionName) {
        if (motionName != null && motionName.equals(currentlyPlayingMotion)) {
            currentlyPlayingMotion = null;
            notifyDataSetChanged(); // Refresh all items
        }
    }
    
    /**
     * Get the last attempted motion name for debugging
     * @return Last motion name that was attempted to play
     */
    public String getLastAttemptedMotion() {
        return lastAttemptedMotion != null ? lastAttemptedMotion : "None";
    }
    
    /**
     * Format motion name into readable description
     * @param motionName Raw motion name
     * @return Formatted description
     */
    private String formatMotionDescription(String motionName) {
        // Remove numeric prefix and underscores for readability
        String formatted = motionName.replaceAll("^\\d+_", "") // Remove leading numbers
                                   .replaceAll("_", " ");     // Replace underscores with spaces
        
        // Capitalize first letter of each word
        String[] words = formatted.split(" ");
        StringBuilder sb = new StringBuilder();
        for (String word : words) {
            if (word.length() > 0) {
                sb.append(Character.toUpperCase(word.charAt(0)));
                if (word.length() > 1) {
                    sb.append(word.substring(1).toLowerCase());
                }
                sb.append(" ");
            }
        }
        
        return sb.toString().trim();
    }
    
    /**
     * ViewHolder class for motion grid items
     */
    static class MotionViewHolder extends RecyclerView.ViewHolder {
        TextView motionName;
        TextView motionDescription;
        Button playButton;
        
        MotionViewHolder(@NonNull View itemView) {
            super(itemView);
            motionName = itemView.findViewById(R.id.motionName);
            motionDescription = itemView.findViewById(R.id.motionDescription);
            playButton = itemView.findViewById(R.id.playButton);
        }
    }
}