package id.jristudio.leicaish.ui

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.View
import id.jristudio.leicaish.model.TickGate

/** Never substitute a one-shot vibration or View feedback for a missing primitive. */
internal class ZoomPulse(private val app:Context) {
    private val gate=TickGate()
    private val motor:Vibrator? by lazy {
        if (Build.VERSION.SDK_INT<31) null else runCatching {
            app.getSystemService(VibratorManager::class.java)?.defaultVibrator?.takeIf {
                it.hasVibrator() && it.areAllPrimitivesSupported(
                    VibrationEffect.Composition.PRIMITIVE_LOW_TICK, VibrationEffect.Composition.PRIMITIVE_TICK)
            }
        }.getOrNull()
    }
    private val light by lazy {
        if (Build.VERSION.SDK_INT>=31) VibrationEffect.startComposition()
            .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK,.19f).compose() else null
    }
    private val detent by lazy {
        VibrationEffect.startComposition().addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK,.32f).compose()
    }
    private val attributes by lazy { AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build() }
    @Suppress("DEPRECATION")
    fun tick(view:View,major:Boolean) {
        val v=motor ?: return
        if(!view.isHapticFeedbackEnabled || !gate.accept(SystemClock.uptimeMillis(),major)) return
        runCatching {
            if (Settings.System.getInt(app.contentResolver,Settings.System.HAPTIC_FEEDBACK_ENABLED,1)==1) {
                val effect=if (major) detent else light
                if(effect!=null) v.vibrate(effect,attributes)
            }
        }
    }
}
