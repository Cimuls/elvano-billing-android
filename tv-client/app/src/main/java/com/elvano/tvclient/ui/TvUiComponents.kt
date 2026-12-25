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
        consoleType: String, timeText: String, costText: String, status: String): LinearLayout {
        val warning = status == "WARNING"
        val accent = if (warning) ElvanoTheme.FoxOrange else ElvanoTheme.ElectricBlue
        val card = LinearLayout(context).apply {
            orientation = if (warning) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = if (warning) Gravity.CENTER else Gravity.CENTER_VERTICAL
            background = CutCornerDrawable(Color.argb(if (warning) 235 else 204, 8, 11, 18), accent, dpToPx(context, 12), dpToPx(context, if (warning) 2 else 1))
            setPadding(
                dpToPx(context, if (warning) 22 else 7),
                dpToPx(context, if (warning) 12 else 6),
                dpToPx(context, if (warning) 22 else 12),
                dpToPx(context, if (warning) 12 else 6)
            )
            elevation = dpToPx(context, 8).toFloat()
        }
        card.addView(View(context).apply { setBackgroundColor(accent) },
            if (warning) LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(context, 3))
            else LinearLayout.LayoutParams(dpToPx(context, 3), ViewGroup.LayoutParams.MATCH_PARENT))
        val labels = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = if (warning) Gravity.CENTER else Gravity.CENTER_VERTICAL
            setPadding(if (warning) 0 else dpToPx(context, 15), if (warning) dpToPx(context, 8) else 0, 0, 0)
        }
        labels.addView(label(context, unitLabel + " • " + (if (warning) "PERINGATAN" else "BERMAIN"), 13f, Color.rgb(148,163,184), true).apply {
            tag = "tv_header"
            if (warning) gravity = Gravity.CENTER
        })
        labels.addView(label(context, timeText, 25f * (config.timerScalePercent.coerceIn(85,110) / 100f), if (warning) ElvanoTheme.FoxOrange else Color.WHITE, true).apply {
            tag = "tv_timer"
            typeface = Typeface.create("sans-serif-monospace", Typeface.BOLD)
            setPadding(0, dpToPx(context, 2), 0, 0)
            letterSpacing = 0.01f
            if (warning) gravity = Gravity.CENTER
        })
        labels.addView(label(context, if (warning) "HUBUNGI ADMIN UNTUK TAMBAH WAKTU" else "AKTIF", 11f, if (warning) ElvanoTheme.TextSecondary else ElvanoTheme.TextSecondary, true).apply {
            tag = "tv_status"
            gravity = if (warning) Gravity.CENTER else Gravity.START
            textAlignment = if (warning) View.TEXT_ALIGNMENT_CENTER else View.TEXT_ALIGNMENT_VIEW_START
            visibility = if (warning) View.VISIBLE else View.GONE
            if (warning) {
                alpha = 1f
                android.animation.ObjectAnimator.ofFloat(this, View.ALPHA, 1f, 0.72f, 1f).apply {
                    duration = 1000L
                    repeatCount = android.animation.ValueAnimator.INFINITE
                    start()
                }
            }
        })
        card.addView(labels, LinearLayout.LayoutParams(
            if (warning) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        return card
    }

    private fun bitmapFromBase64(value: String): Bitmap? {
        if (value.isBlank()) return null
        return try {
            val bytes = Base64.decode(value, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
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

    fun createStandbyScreen(context: Context, unitId: Int, connected: Boolean, config: TvDisplayConfig = TvDisplayConfig()): View {
        val root = FrameLayout(context).apply { setBackgroundColor(ElvanoTheme.BgPrimary) }
        applyFullScreenBackground(root, config.standbyBackgroundBase64)
        addEdgeAccents(context, root)
        val center = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = CutCornerDrawable(Color.argb(242, 21,27,39), ElvanoTheme.ElectricBlueDark, dpToPx(context,22), dpToPx(context,2))
            setPadding(dpToPx(context,30), dpToPx(context,24), dpToPx(context,30), dpToPx(context,24))
        }
        val mascot = bitmapFromBase64(config.standbyMascotBase64)
        val mascotView: View = if (mascot != null) ImageView(context).apply {
            setImageBitmap(mascot)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Maskot Elvano"
        } else FoxMascotView(context)
        center.addView(mascotView, LinearLayout.LayoutParams(dpToPx(context,190), dpToPx(context,220)).apply { rightMargin = dpToPx(context,22) })
        val details = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        val logo = bitmapFromBase64(config.brandLogoBase64)
        details.addView(ImageView(context).apply {
            if (logo != null) setImageBitmap(logo) else setImageResource(R.drawable.elvano_logo_header)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "Elvano Station"
        }, LinearLayout.LayoutParams(dpToPx(context,300), dpToPx(context,90)))
        details.addView(label(context, "UNIT " + unitId.toString().padStart(2,'0'), 46f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dpToPx(context,10), 0, dpToPx(context,6))
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
        })
        details.addView(label(context, config.standbyMessage.ifBlank { "SIAP DIMAINKAN" }, 21f, ElvanoTheme.LimeGreen, true).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.05f
        })
        center.addView(details)
        root.addView(center, FrameLayout.LayoutParams(-2,-2,Gravity.CENTER))
        val dot = View(context).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(if (connected) ElvanoTheme.LimeGreen else ElvanoTheme.FoxOrange)
            }
        }
        root.addView(dot, FrameLayout.LayoutParams(dpToPx(context,10),dpToPx(context,10),Gravity.BOTTOM or Gravity.START).apply {
            leftMargin=dpToPx(context,48); bottomMargin=dpToPx(context,48)
        })
        root.addView(label(context, config.brandTagline.ifBlank { "MORE THAN GAMING. IT'S YOUR PLAYGROUND." }, 12f, ElvanoTheme.TextSecondary),
            FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM or Gravity.END).apply {
                rightMargin=dpToPx(context,48); bottomMargin=dpToPx(context,42)
            })
        return root
    }

    fun createLockScreen(context: Context, unitId: Int, summary: String, config: TvDisplayConfig = TvDisplayConfig()): View {
        val root = FrameLayout(context).apply { setBackgroundColor(ElvanoTheme.BgPrimary) }
        applyFullScreenBackground(root, config.expiredBackgroundBase64)
        addEdgeAccents(context, root)
        val panel = LinearLayout(context).apply {
            orientation=LinearLayout.HORIZONTAL
            gravity=Gravity.CENTER
            background=CutCornerDrawable(ElvanoTheme.BgSecondary,ElvanoTheme.FoxOrange,dpToPx(context,24),dpToPx(context,2))
            setPadding(dpToPx(context,28),dpToPx(context,24),dpToPx(context,28),dpToPx(context,24))
        }
        val brand = LinearLayout(context).apply { orientation=LinearLayout.VERTICAL; gravity=Gravity.CENTER }
        val mascot = bitmapFromBase64(config.expiredMascotBase64)
        val mascotView: View = if (mascot != null) ImageView(context).apply {
            setImageBitmap(mascot)
            scaleType=ImageView.ScaleType.FIT_CENTER
            contentDescription="Maskot Elvano waktu habis"
        } else FoxMascotView(context)
        brand.addView(mascotView,LinearLayout.LayoutParams(dpToPx(context,220),dpToPx(context,220)))
        val logo = bitmapFromBase64(config.brandLogoBase64)
        brand.addView(ImageView(context).apply {
            if (logo != null) setImageBitmap(logo) else setImageResource(R.drawable.elvano_logo_header)
            scaleType=ImageView.ScaleType.FIT_CENTER
            contentDescription="Elvano Station"
        },LinearLayout.LayoutParams(dpToPx(context,230),dpToPx(context,82)))
        panel.addView(brand,LinearLayout.LayoutParams(dpToPx(context,250),-2))
        val details=LinearLayout(context).apply {
            orientation=LinearLayout.VERTICAL
            gravity=Gravity.CENTER_VERTICAL
            setPadding(dpToPx(context,24),0,0,0)
        }
        details.addView(label(context,"UNIT "+unitId.toString().padStart(2,'0'),18f,ElvanoTheme.LimeGreen,true).apply {
            background=CutCornerDrawable(ElvanoTheme.BgPrimary,ElvanoTheme.LimeGreenDark,dpToPx(context,8),dpToPx(context,1))
            setPadding(dpToPx(context,12),dpToPx(context,7),dpToPx(context,12),dpToPx(context,7))
        },LinearLayout.LayoutParams(-2,-2))
        details.addView(label(context,config.expiredTitle.ifBlank { "WAKTU HABIS" },48f,ElvanoTheme.FoxOrange,true).apply {
            typeface=Typeface.create("sans-serif-black",Typeface.BOLD)
            setPadding(0,dpToPx(context,13),0,dpToPx(context,9))
        })
        if (summary.isNotBlank()) details.addView(label(context,summary,19f,Color.WHITE,true).apply { setPadding(0,0,0,dpToPx(context,12)) })
        details.addView(label(context,config.expiredMessage.ifBlank { "Silakan ke kasir untuk pembayaran atau perpanjang sesi." },17f,ElvanoTheme.TextSecondary))
        panel.addView(details,LinearLayout.LayoutParams(0,-2,1f))
        root.addView(panel,FrameLayout.LayoutParams(
            (context.resources.displayMetrics.widthPixels*.88f).toInt().coerceAtMost(dpToPx(context,900)),-2,Gravity.CENTER))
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
