package com.elvano.tvclient.ui

import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.elvano.tvclient.R
import com.elvano.tvclient.FoxMascotView
import com.elvano.tvclient.model.TvDisplayConfig

object TvUiComponents {
    fun dpToPx(context: Context, dp: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp.toFloat(), context.resources.displayMetrics).toInt()

    private fun label(c: Context, value: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(c).apply {
            text = value; setTextColor(color); textSize = size; includeFontPadding = false
            typeface = if (bold) Typeface.create("sans-serif", Typeface.BOLD) else Typeface.create("sans-serif", Typeface.NORMAL)
        }

    fun createOverlayCard(context: Context, config: TvDisplayConfig, unitLabel: String,
        timeText: String, status: String): LinearLayout {
        val warning = status == "WARNING"
        val foreground = if (warning) Color.parseColor("#080B12") else Color.parseColor("#F1F5F9")
        val accent = if (warning) Color.parseColor("#080B12") else Color.parseColor("#40B7FF00")
        val opacity = config.bgOpacityPercent.coerceIn(75, 85) * 255 / 100
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                setColor(if (warning) Color.parseColor("#FF7518") else Color.argb(opacity, 8, 11, 18))
                setStroke(dpToPx(context, 1), accent)
                cornerRadius = dpToPx(context, 999).toFloat()
            }
            setPadding(dpToPx(context, 11), dpToPx(context, 5), dpToPx(context, 11), dpToPx(context, 5))
            elevation = dpToPx(context, 2).toFloat()
        }
        val dot = View(context).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(if (warning) Color.parseColor("#080B12") else Color.parseColor("#B7FF00"))
            }
        }
        card.addView(dot, LinearLayout.LayoutParams(dpToPx(context, 8), dpToPx(context, 8)).apply {
            rightMargin = dpToPx(context, 7)
        })
        card.addView(label(context, unitLabel, 12.5f, foreground, true).apply {
            tag = "tv_header"
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dpToPx(context, 7) })
        val timerScale = config.timerScalePercent.coerceIn(90, 110) / 100f
        val timer = label(context, timeText, (16.5f * timerScale).coerceIn(16f, 18f), foreground, true).apply {
            tag = "tv_timer"
            typeface = Typeface.create("monospace", Typeface.BOLD)
            if (android.os.Build.VERSION.SDK_INT >= 21) fontFeatureSettings = "tnum"
        }
        card.addView(timer)
        return card
    }

    private fun bitmapFromBase64(value: String): Bitmap? {
        if (value.isBlank()) return null
        return try {
            val bytes = Base64.decode(value, Base64.DEFAULT)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / sample > 1200 || bounds.outHeight / sample > 700) sample *= 2
            val options = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        } catch (_: Exception) { null }
    }

    private fun applyFullScreenBackground(root: FrameLayout, encoded: String) {
        bitmapFromBase64(encoded)?.let { bitmap ->
            root.addView(ImageView(root.context).apply {
                setImageBitmap(bitmap)
                scaleType = ImageView.ScaleType.CENTER_CROP
                alpha = 0.42f
                contentDescription = "Latar Elvano kustom"
            }, FrameLayout.LayoutParams(-1, -1))
        }
        root.addView(HexGridBackdrop(root.context), FrameLayout.LayoutParams(-1, -1))
    }

    fun createStandbyScreen(context: Context, unitId: Int, connected: Boolean, config: TvDisplayConfig = TvDisplayConfig(), waitingForCashier: Boolean = false): View {
        val root = FrameLayout(context).apply {
            setBackgroundColor(ElvanoTheme.BgPrimary)
            setPadding(dpToPx(context, 24), dpToPx(context, 24), dpToPx(context, 24), dpToPx(context, 24))
        }
        applyFullScreenBackground(root, config.standbyBackgroundBase64)
        val center = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        val logo = bitmapFromBase64(config.brandLogoBase64)
        center.addView(ImageView(context).apply {
            if (logo != null) setImageBitmap(logo) else setImageResource(R.drawable.elvano_logo_header)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = config.brandName
        }, LinearLayout.LayoutParams(dpToPx(context, 260), dpToPx(context, 76)))
        center.addView(label(context, "U$unitId  •  SIAP", 24f, ElvanoTheme.OnAccent, true).apply {
            gravity = Gravity.CENTER
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(ElvanoTheme.LimeGreen)
                cornerRadius = dpToPx(context, 999).toFloat()
            }
            setPadding(dpToPx(context, 24), dpToPx(context, 10), dpToPx(context, 24), dpToPx(context, 10))
        }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dpToPx(context, 16) })
        root.addView(center, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        return root
    }

    fun createLockScreen(context: Context, unitId: Int, summary: String, config: TvDisplayConfig = TvDisplayConfig()): View {
        val root = FrameLayout(context).apply {
            setBackgroundColor(ElvanoTheme.BgPrimary)
            setPadding(dpToPx(context, 24), dpToPx(context, 24), dpToPx(context, 24), dpToPx(context, 24))
        }
        applyFullScreenBackground(root, config.expiredBackgroundBase64)
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.argb(235, 8, 11, 18))
                cornerRadius = dpToPx(context, 20).toFloat()
                setStroke(dpToPx(context, 1), ElvanoTheme.FoxOrange)
            }
            setPadding(dpToPx(context, 36), dpToPx(context, 28), dpToPx(context, 36), dpToPx(context, 28))
        }
        panel.addView(label(context, "WAKTU HABIS", 30f, ElvanoTheme.FoxOrange, true).apply {
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
        })
        panel.addView(label(context, "U$unitId  •  00:00:00", 25f, ElvanoTheme.TextPrimary, true).apply {
            gravity = Gravity.CENTER
            typeface = Typeface.create("monospace", Typeface.BOLD)
            if (android.os.Build.VERSION.SDK_INT >= 21) fontFeatureSettings = "tnum"
            setPadding(0, dpToPx(context, 10), 0, dpToPx(context, 10))
        })
        panel.addView(label(context, "Hubungi kasir", 18f, ElvanoTheme.TextSecondary, true).apply {
            gravity = Gravity.CENTER
        })
        root.addView(panel, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        return root
    }

    private fun addEdgeAccents(c: Context, root: FrameLayout) {
        root.addView(View(c).apply { setBackgroundColor(ElvanoTheme.ElectricBlue) },
            FrameLayout.LayoutParams(dpToPx(c,170),dpToPx(c,3),Gravity.TOP or Gravity.START).apply { leftMargin=dpToPx(c,48); topMargin=dpToPx(c,38) })
        root.addView(View(c).apply { setBackgroundColor(ElvanoTheme.LimeGreen) },
            FrameLayout.LayoutParams(dpToPx(c,100),dpToPx(c,3),Gravity.BOTTOM or Gravity.END).apply { rightMargin=dpToPx(c,48); bottomMargin=dpToPx(c,38) })
    }

    fun createFocusableTvButton(context: Context, label: String, accentHex: String = "#00A3FF", onClick: () -> Unit): Button {
        val accent = try { Color.parseColor(accentHex) } catch (_: Exception) { ElvanoTheme.ElectricBlueGlow }
        val normal = CutCornerDrawable(ElvanoTheme.BgSecondary,ElvanoTheme.BgAlternative,dpToPx(context,9),dpToPx(context,1))
        val focused = CutCornerDrawable(Color.rgb(12,38,65),accent,dpToPx(context,9),dpToPx(context,3))
        val pressed = CutCornerDrawable(Color.rgb(7,22,42),ElvanoTheme.LimeGreen,dpToPx(context,9),dpToPx(context,2))
        return Button(context).apply {
            text=label; setTextColor(Color.WHITE); textSize=15f; setTypeface(Typeface.DEFAULT_BOLD)
            isFocusable=true; isFocusableInTouchMode=false; backgroundTintList=null
            background=android.graphics.drawable.StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed),pressed)
                addState(intArrayOf(android.R.attr.state_focused),focused)
                addState(intArrayOf(android.R.attr.state_hovered),focused)
                addState(intArrayOf(),normal)
            }
            gravity=Gravity.CENTER; setPadding(dpToPx(context,20),dpToPx(context,10),dpToPx(context,20),dpToPx(context,10))
            onFocusChangeListener=View.OnFocusChangeListener { v, hasFocus ->
                v.animate().scaleX(if(hasFocus)1.03f else 1f).scaleY(if(hasFocus)1.03f else 1f).setDuration(120).start()
            }
            setOnClickListener { onClick() }
        }
    }
}

private class CutCornerDrawable(private val fillColor:Int,private val strokeColor:Int,private val cut:Int,private val strokeWidth:Int):Drawable(){
    private val fill=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=fillColor;style=Paint.Style.FILL}
    private val stroke=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=strokeColor;style=Paint.Style.STROKE;this.strokeWidth=this@CutCornerDrawable.strokeWidth.toFloat()}
    override fun draw(canvas:Canvas){
        val b=bounds; val inset=stroke.strokeWidth/2f; val c=cut.toFloat()
        val p=Path().apply{
            moveTo(b.left+c,b.top+inset);lineTo(b.right-c,b.top+inset);lineTo(b.right-inset,b.top+c)
            lineTo(b.right-inset,b.bottom-c);lineTo(b.right-c,b.bottom-inset);lineTo(b.left+c,b.bottom-inset)
            lineTo(b.left+inset,b.bottom-c);lineTo(b.left+inset,b.top+c);close()
        }
        canvas.drawPath(p,fill);canvas.drawPath(p,stroke)
    }
    override fun setAlpha(alpha:Int){fill.alpha=alpha;stroke.alpha=alpha;invalidateSelf()}
    override fun setColorFilter(colorFilter:ColorFilter?){fill.colorFilter=colorFilter;stroke.colorFilter=colorFilter;invalidateSelf()}
    @Deprecated("Deprecated in Java") override fun getOpacity()=PixelFormat.TRANSLUCENT
}

private class HexGridBackdrop(context:Context):View(context){
    private val hex=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=Color.rgb(35,56,79);alpha=85;style=Paint.Style.STROKE;strokeWidth=1.2f}
    private val speed=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=ElvanoTheme.ElectricBlue;alpha=70;style=Paint.Style.STROKE;strokeWidth=3f}
    override fun onDraw(canvas:Canvas){
        super.onDraw(canvas);val r=34f;val dx=r*1.72f;val dy=r*1.5f;var row=0;var y=-r
        while(y<height+r){var x=-r+if(row%2==0)0f else dx/2f
            while(x<width+r){val p=Path();for(i in 0..6){val a=Math.PI/3.0*i;val px=x+r*kotlin.math.cos(a).toFloat();val py=y+r*kotlin.math.sin(a).toFloat();if(i==0)p.moveTo(px,py)else p.lineTo(px,py)};canvas.drawPath(p,hex);x+=dx}
            y+=dy;row++
        }
        val streak=Path().apply{moveTo(0f,height*.22f);lineTo(width*.12f,height*.10f);lineTo(width*.24f,height*.10f);moveTo(width.toFloat(),height*.78f);lineTo(width*.88f,height*.90f);lineTo(width*.75f,height*.90f)}
        canvas.drawPath(streak,speed)
    }
}
