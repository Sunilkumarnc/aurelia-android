package studio.aurelia

import android.app.Application
import android.content.Context
import androidx.work.Configuration
import studio.aurelia.data.Journal

class Aurelia : Application(), Configuration.Provider {
    val journal by lazy { Journal(this) }
    override val workManagerConfiguration by lazy { Configuration.Builder().build() }
}

val Context.journal get() = (applicationContext as Aurelia).journal
