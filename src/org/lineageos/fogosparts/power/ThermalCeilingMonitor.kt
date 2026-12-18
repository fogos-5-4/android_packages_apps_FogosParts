/*
 * Copyright (C) 2026 The LineageOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.lineageos.fogosparts.power

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper

/**
 * Lightweight thermal ceiling controller for Moto G34 (fogos).
 *
 * When a user-selected thermal ceiling is active (not System Default), monitors
 * battery temperature while plugged in and temporarily caps charging current via
 * MMI_VOTER until temperature drops below (ceiling - hysteresis).
 */
object ThermalCeilingMonitor {

    private const val POLL_INTERVAL_MS = 3000L

    private val handler = Handler(Looper.getMainLooper())
    private var appContext: Context? = null
    private var receiverRegistered = false
    private var polling = false
    private var throttled = false

    private val powerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            syncState(context.applicationContext)
        }
    }

    private val pollRunnable = object : Runnable {
        override fun run() {
            val ctx = appContext ?: return
            evaluateAndSchedule(ctx)
        }
    }

    fun isThrottling(): Boolean = throttled

    @Synchronized
    fun syncState(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx

        val ceilingC = BatteryControlUtils.getThermalCeilingC(ctx)
        if (ceilingC == BatteryControlUtils.SYSTEM_DEFAULT) {
            stopPolling()
            unregisterPowerReceiver(ctx)
            if (throttled) {
                throttled = false
                BatteryControlUtils.applyEffectiveCurrentLimit(ctx, thermalThrottled = false)
            }
            return
        }

        registerPowerReceiver(ctx)

        val batteryIntent = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val plugged = (batteryIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        if (!plugged) {
            stopPolling()
            if (throttled) {
                throttled = false
                BatteryControlUtils.applyEffectiveCurrentLimit(ctx, thermalThrottled = false)
            }
            return
        }

        if (!polling) {
            polling = true
            handler.removeCallbacks(pollRunnable)
            evaluateAndSchedule(ctx)
        }
    }

    private fun evaluateAndSchedule(context: Context) {
        val ceilingC = BatteryControlUtils.getThermalCeilingC(context)
        if (ceilingC == BatteryControlUtils.SYSTEM_DEFAULT) {
            syncState(context)
            return
        }

        val tempDeciC = BatteryControlUtils.readBatteryTempDeciC(context)
        if (tempDeciC != null) {
            val highThreshold = ceilingC * 10
            val resumeThreshold = (ceilingC - BatteryControlUtils.THERMAL_HYSTERESIS_C) * 10
            val nextThrottled = when {
                tempDeciC >= highThreshold -> true
                tempDeciC <= resumeThreshold -> false
                else -> throttled
            }
            if (nextThrottled != throttled) {
                throttled = nextThrottled
                BatteryControlUtils.applyEffectiveCurrentLimit(context, throttled)
            }
        }

        if (polling) {
            handler.postDelayed(pollRunnable, POLL_INTERVAL_MS)
        }
    }

    private fun stopPolling() {
        polling = false
        handler.removeCallbacks(pollRunnable)
    }

    private fun registerPowerReceiver(context: Context) {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        context.registerReceiver(powerReceiver, filter)
        receiverRegistered = true
    }

    private fun unregisterPowerReceiver(context: Context) {
        if (!receiverRegistered) return
        runCatching { context.unregisterReceiver(powerReceiver) }
        receiverRegistered = false
    }
}
