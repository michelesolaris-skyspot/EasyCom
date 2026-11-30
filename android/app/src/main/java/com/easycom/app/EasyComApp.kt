package com.easycom.app

import android.app.Application
import com.easycom.app.data.EasyComPrefs
import com.easycom.app.data.FirebaseRepository
import com.easycom.app.service.LiveKitSessionManager
import com.easycom.app.service.NotificationChannels
import org.osmdroid.config.Configuration

class EasyComApp : Application() {

    lateinit var prefs: EasyComPrefs
        private set
    lateinit var repository: FirebaseRepository
        private set
    lateinit var liveKitManager: LiveKitSessionManager
        private set

    override fun onCreate() {
        super.onCreate()
        Configuration.getInstance().userAgentValue = packageName
        NotificationChannels.createAll(this)

        prefs = EasyComPrefs(this)
        repository = FirebaseRepository()
        liveKitManager = LiveKitSessionManager(this, repository)
    }
}
