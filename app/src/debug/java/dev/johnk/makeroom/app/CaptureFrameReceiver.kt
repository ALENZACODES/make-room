package dev.johnk.makeroom.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.johnk.makeroom.ui.DinnerState

/** Debug builds only. Sets the capture frame named by the "frame" extra. */
class CaptureFrameReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val frame = intent.getStringExtra("frame") ?: return
        val ok = DinnerState.applyCaptureFrame(frame)
        android.util.Log.i("MakeRoomTap", "Capture frame " + frame + " applied=" + ok)
    }
}
