package com.antigravity.monopoly.audio

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

enum class GameSfx {
    DICE_ROLL,
    STEP_TICK,
    CASH_GAIN,
    BUY_OR_UPGRADE,
    RENT_OR_TAX,
    CARD_USE,
    VICTORY
}

/**
 * Lightweight zero-asset procedural tone & haptic feedback manager.
 */
class SoundAndHapticFeedback(private val context: Context) {

    private var toneGenerator: ToneGenerator? = runCatching {
        ToneGenerator(AudioManager.STREAM_MUSIC, 65)
    }.getOrNull()

    private val vibrator: Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }.getOrNull()

    fun play(sfx: GameSfx, soundEnabled: Boolean, hapticEnabled: Boolean) {
        if (soundEnabled) {
            runCatching {
                val tg = toneGenerator ?: return@runCatching
                when (sfx) {
                    GameSfx.DICE_ROLL -> tg.startTone(ToneGenerator.TONE_PROP_BEEP, 70)
                    GameSfx.STEP_TICK -> tg.startTone(ToneGenerator.TONE_PROP_ACK, 35)
                    GameSfx.CASH_GAIN -> tg.startTone(ToneGenerator.TONE_PROP_PROMPT, 130)
                    GameSfx.BUY_OR_UPGRADE -> tg.startTone(ToneGenerator.TONE_CDMA_ALERT_INCALL_LITE, 140)
                    GameSfx.RENT_OR_TAX -> tg.startTone(ToneGenerator.TONE_PROP_NACK, 160)
                    GameSfx.CARD_USE -> tg.startTone(ToneGenerator.TONE_CDMA_PIP, 110)
                    GameSfx.VICTORY -> tg.startTone(ToneGenerator.TONE_CDMA_MED_L, 280)
                }
            }
        }
        if (hapticEnabled) {
            runCatching {
                val vib = vibrator ?: return@runCatching
                if (!vib.hasVibrator()) return@runCatching
                val durationMs = when (sfx) {
                    GameSfx.STEP_TICK -> 12L
                    GameSfx.DICE_ROLL, GameSfx.CARD_USE -> 25L
                    GameSfx.BUY_OR_UPGRADE, GameSfx.CASH_GAIN -> 35L
                    GameSfx.RENT_OR_TAX -> 55L
                    GameSfx.VICTORY -> 90L
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vib.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vib.vibrate(durationMs)
                }
            }
        }
    }

    fun release() {
        runCatching { toneGenerator?.release() }
        toneGenerator = null
    }
}
