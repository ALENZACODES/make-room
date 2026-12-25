package dev.johnk.makeroom.app

import android.app.Application
import com.pico.spatial.ui.foundation.dsl.launch
import dev.johnk.makeroom.mainApp

class MakeRoomApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        launch(::mainApp)
    }
}
