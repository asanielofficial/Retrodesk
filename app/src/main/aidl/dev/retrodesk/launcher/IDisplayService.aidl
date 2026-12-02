package dev.retrodesk.launcher;

import android.view.Surface;
import android.view.MotionEvent;

// Runs under Shizuku as the shell user. Every method has a fixed code; 16777114 is Shizuku's destroy hook.
interface IDisplayService {
    void destroy() = 16777114;
    int create(in Surface surface, int width, int height, int dpi) = 1;
    void resize(int displayId, int width, int height, int dpi) = 2;
    void setSurface(int displayId, in Surface surface) = 3;
    void release(int displayId) = 4;
    String launch(int displayId, String component) = 5;
    oneway void touch(int displayId, in MotionEvent event) = 6;
    oneway void key(int displayId, int keyCode) = 7;
    String lastError() = 8;
    // Runs a shell command as the shell user and returns its output (Command Prompt).
    String exec(String command) = 9;
}
