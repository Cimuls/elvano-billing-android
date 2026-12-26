package id.elvano.tv

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val screen = TextView(this).apply {
            text = "ELVANO STATION\n\nANDROID TV CLIENT\n\nMenunggu koneksi billing..."
            textSize = 24f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(10, 14, 24))
            gravity = Gravity.CENTER
            setPadding(32, 32, 32, 32)
        }
        setContentView(screen)
    }
}
