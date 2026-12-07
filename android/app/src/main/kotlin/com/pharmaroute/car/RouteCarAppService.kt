package com.pharmaroute.car

import android.content.Intent
import androidx.car.app.CarAppService
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.validation.HostValidator
import com.pharmaroute.BuildConfig

/**
 * Android Auto entry point. Shows the day's stops on the car screen; the phone app stays the place
 * for editing, optimizing and signatures.
 */
class RouteCarAppService : CarAppService() {
    override fun createHostValidator(): HostValidator =
        if (BuildConfig.DEBUG) {
            HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        } else {
            // Android Auto and the other Google car hosts.
            HostValidator.Builder(applicationContext)
                .addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample)
                .build()
        }

    override fun onCreateSession(): Session = RouteSession()
}

private class RouteSession : Session() {
    override fun onCreateScreen(intent: Intent): Screen = RouteListScreen(carContext)
}
