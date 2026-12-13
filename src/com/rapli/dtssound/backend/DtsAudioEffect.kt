/*
 * Copyright (C) 2026 The Shinkai Project
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.rapli.dtssound.backend

import android.media.audiofx.AudioEffect
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

class DtsEffectException(val statusCode: Int, message: String) : RuntimeException(message) {
    val isDeadObject: Boolean
        get() = statusCode == AudioEffect.ERROR_DEAD_OBJECT || statusCode == -7
}

/**
 * Direct AudioEffect wrapper matching stock `android.media.audiofx.DtsAudio` wire protocol.
 */
class DtsAudioEffect(
    typeUuid: UUID,
    implUuid: UUID,
    priority: Int,
    audioSession: Int,
) : AudioEffect(typeUuid, implUuid, priority, audioSession) {

    fun setIntParam(paramId: Int, value: Int) {
        setIntArrayParam(paramId, intArrayOf(value))
    }

    fun setIntArrayParam(paramId: Int, values: IntArray) {
        val status = setParameter(intToBytes(paramId), intsToBytes(values))
        if (status < 0) {
            throw DtsEffectException(status, "setParameter($paramId) failed with $status")
        }
    }

    fun getIntParam(paramId: Int, vararg args: Int): Int {
        val paramBytes = intsToBytes(intArrayOf(paramId, *args))
        val valueBytes = ByteArray(4)
        val count = getParameter(paramBytes, valueBytes)
        if (count < 0) {
            throw DtsEffectException(count, "getParameter($paramId) failed with $count")
        }
        return bytesToInt(valueBytes)
    }

    fun getIntArrayParam(paramId: Int, expectedCount: Int): IntArray {
        val paramBytes = intToBytes(paramId)
        val valueBytes = ByteArray(expectedCount * 4)
        val count = getParameter(paramBytes, valueBytes)
        if (count < 0) {
            throw DtsEffectException(count, "getParameter($paramId) failed with $count")
        }
        val actualInts = (count / 4).coerceAtMost(expectedCount)
        val result = IntArray(actualInts)
        val buf = ByteBuffer.wrap(valueBytes).order(ByteOrder.nativeOrder())
        for (i in 0 until actualInts) {
            result[i] = buf.getInt(i * 4)
        }
        return result
    }

    fun getStringParam(paramId: Int): String {
        val lenBytes = ByteArray(4)
        val lenStatus = getParameter(
            intsToBytes(intArrayOf(paramId, DtsEagleV2Params.STRING_LEN_QUERY_MAGIC)),
            lenBytes,
        )
        if (lenStatus < 0) {
            throw DtsEffectException(lenStatus, "getStringParam len($paramId) failed with $lenStatus")
        }
        val size = bytesToInt(lenBytes)
        if (size <= 0 || size > 65536) return ""
        val strBytes = ByteArray(size)
        val strStatus = getParameter(intsToBytes(intArrayOf(paramId, 0)), strBytes)
        if (strStatus < 0) {
            throw DtsEffectException(strStatus, "getStringParam body($paramId) failed with $strStatus")
        }
        val effectiveLen = strStatus.coerceIn(0, strBytes.size)
        return String(strBytes, 0, effectiveLen, Charsets.UTF_8).trimEnd('\u0000')
    }

    fun setFrameworkEnabled(enable: Boolean) {
        val status = setEnabled(enable)
        if (status < 0) {
            throw DtsEffectException(status, "setEnabled($enable) failed with $status")
        }
    }

    companion object {
        fun intToBytes(value: Int): ByteArray =
            ByteBuffer.allocate(4).order(ByteOrder.nativeOrder()).putInt(value).array()

        fun intsToBytes(values: IntArray): ByteArray {
            val buf = ByteBuffer.allocate(values.size * 4).order(ByteOrder.nativeOrder())
            for (v in values) buf.putInt(v)
            return buf.array()
        }

        fun bytesToInt(bytes: ByteArray): Int =
            ByteBuffer.wrap(bytes).order(ByteOrder.nativeOrder()).getInt(0)

        fun dbToQ12(db: Int): Int {
            val clampedDb = db.coerceIn(-12, 12)
            val linear = (10.0.pow(clampedDb / 20.0) * DtsEagleV2Params.Q12_UNITY).roundToInt()
            return linear.coerceIn(DtsEagleV2Params.Q12_MIN, DtsEagleV2Params.Q12_MAX)
        }

        fun q12ToDb(q12: Int): Int {
            if (q12 <= 0) return 0
            return (20.0 * log10(q12.toDouble() / DtsEagleV2Params.Q12_UNITY))
                .roundToInt()
                .coerceIn(-12, 12)
        }
    }
}
