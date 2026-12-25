package id.elvano.admin

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val screen = TextView(this).apply {
            text = "ELVANO STATION\n\nADMIN BILLING\n\nAplikasi kasir siap dikembangkan."
            textSize = 22f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(10, 14, 24))
            gravity = Gravity.CENTER
            setPadding(28, 28, 28, 28)
        }
        setContentView(screen)
    }
}
