package io.injector

import android.app.Application
import com.topjohnwu.superuser.Shell

class InjectorApp : Application() {

    companion object {
        init {
            Shell.enableVerboseLogging = false
            Shell.setDefaultBuilder(
                Shell.Builder.create()
                    .setFlags(0)
                    .setTimeout(5)
            )
        }

        lateinit var instance: InjectorApp
            private set
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
    }
}
