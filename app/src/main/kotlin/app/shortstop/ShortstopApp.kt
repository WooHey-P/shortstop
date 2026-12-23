package app.shortstop

import android.app.Application
import android.content.Context
import app.shortstop.data.Store

class ShortstopApp : Application() {
    val store by lazy { Store(this) }
}

val Context.store: Store get() = (applicationContext as ShortstopApp).store
