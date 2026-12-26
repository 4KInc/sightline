package com.heartlinmachado.sightline.platform

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import com.heartlinmachado.sightline.mainApp

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        launch(::mainApp)
    }
}
