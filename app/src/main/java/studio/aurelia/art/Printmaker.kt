package studio.aurelia.art

import android.graphics.*
import studio.aurelia.domain.Plate
import kotlin.math.*
import kotlin.random.Random

/** Original plates cut in a common 480 × 560 print space. No external image assets. */
object Printmaker {
    private val grain by lazy {
        val random = Random(74)
        val pixels = IntArray(128 * 128) {
            val light = if (random.nextBoolean()) 255 else 0
            Color.argb(random.nextInt(3, 23), light, light, light)
        }
        Bitmap.createBitmap(pixels, 128, 128, Bitmap.Config.ARGB_8888)
    }

    fun draw(canvas: Canvas, width: Float, height: Float, plate: Plate, x: Float = 0f, y: Float = 0f, printHeight: Float = height) {
        if (width <= 0 || height <= 0) return
        val pigments = plate.pigments.map(Color::parseColor)
        val checkpoint = canvas.save()
        canvas.drawRect(0f, 0f, width, height, Paint().apply { color = pigments.last() })
        canvas.clipRect(0f, 0f, width, printHeight)
        val scale = maxOf(width / 480f, printHeight / 560f)
        canvas.translate((width - 480f * scale) / 2, (printHeight - 560f * scale) / 2)
        canvas.scale(scale, scale)
        canvas.clipRect(0f, 0f, 480f, 560f)
        with(Studio(canvas, pigments)) {
            sky()
            canvas.translate(x * 3, y * 2)
            when (plate.id) {
                "renaissance" -> arcade(x, y)
                "dutch" -> stillLife(x)
                "woodblock" -> tide(x)
                "deco" -> theatre(x)
                "surreal" -> garden(x)
                "mono" -> portico(x)
                "minimal" -> balance(x)
                "monsoon" -> rain(x,false)
                "rain" -> rain(x,true)
                "library" -> readingRoom(x)
                "desert" -> dunes(x)
                "dawn" -> peaks(x,false)
                "ink" -> peaks(x,true)
                "botanical" -> branch(x)
                "atlas" -> stars(x)
                "sunday" -> sunlight(x)
                "train" -> railway(x)
                else -> boulevard(x)
            }
        }
        canvas.restoreToCount(checkpoint)
        val paint = Paint().apply { shader = BitmapShader(grain, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT) }
        canvas.drawRect(0f, 0f, width, height, paint)
    }

    private class Studio(val c: Canvas, val p: List<Int>) {
        val ink = Paint(Paint.ANTI_ALIAS_FLAG)
        fun fill(color: Int): Paint = ink.apply { shader = null; style = Paint.Style.FILL; this.color = color }
        fun blend(a: Int, b: Int, t: Float): Int = Color.rgb(
            (Color.red(a) * (1 - t) + Color.red(b) * t).toInt(),
            (Color.green(a) * (1 - t) + Color.green(b) * t).toInt(),
            (Color.blue(a) * (1 - t) + Color.blue(b) * t).toInt()
        )
        fun wash(x: Float, y: Float, u: Float, v: Float, a: Int, b: Int): Paint =
            fill(Color.WHITE).apply { shader = LinearGradient(x, y, u, v, a, b, Shader.TileMode.CLAMP) }
        fun sky() = c.drawRect(-20f, -20f, 500f, 580f, wash(405f, 10f, 75f, 510f, p[0], p[2]))
        fun disc(x: Float, y: Float, r: Float, color: Int) = c.drawCircle(x, y, r, fill(color))
        fun poly(color: Int, vararg xy: Float) {
            val path = Path().apply {
                moveTo(xy[0], xy[1])
                for (i in 2 until xy.size step 2) lineTo(xy[i], xy[i+1])
                close()
            }
            c.drawPath(path, fill(color))
        }
        fun line(x: Float, y: Float, u: Float, v: Float, color: Int, weight: Float = 1f) {
            fill(color).strokeWidth = weight
            c.drawLine(x, y, u, v, ink)
        }
        fun hill(color: Int, start: Float, mid: Float, end: Float) {
            c.drawPath(Path().apply {
                moveTo(-30f, start); cubicTo(160f, start - 100f, 285f, mid, 510f, end)
                lineTo(510f, 590f); lineTo(-30f, 590f); close()
            }, fill(color))
        }
        // A solid wall with an arched opening. The inner return catches a different light.
        fun arch(left: Float, top: Float, right: Float, foot: Float, paint: Paint) {
            val radius = (right - left) / 2
            c.drawPath(Path().apply {
                moveTo(-40f, -40f); lineTo(520f, -40f); lineTo(520f, foot)
                lineTo(right, foot); lineTo(right, top + radius)
                arcTo(left, top, right, top + radius * 2, 0f, -180f, false)
                lineTo(left, foot); lineTo(-40f, foot); close()
            }, paint)
        }
        fun arcade(x: Float, y: Float) {
            c.drawRect(-20f, -20f, 510f, 590f, wash(300f, 50f, 320f, 515f, 0xffdfb98c.toInt(), 0xffb57555.toInt()))
            disc(326f, 221f, 46f, 0xffefd3a1.toInt())
            hill(0xffb78163.toInt(), 378f, 247f, 312f)
            hill(0xff95684f.toInt(), 402f, 315f, 369f)
            hill(0xff695446.toInt(), 463f, 323f, 408f)
            c.translate(x * 4, y * 3)
            // Far parapet and descending sunlit treads.
            poly(p[1], 194f, 402f, 515f, 365f, 515f, 590f, 194f, 590f)
            repeat(11) { i ->
                val a = 162f - i * 17f; val b = 400f + i * 13f
                poly(blend(p[0], p[1], i / 17f), a, b, 520f, b - 44f, 520f, b - 39f, a, b + 6)
                poly(blend(p[2], p[1], i / 16f), a, b + 6, 520f, b - 39f, 520f, b - 31f, a, b + 14)
            }
            c.translate(x * 5, y * 3)
            arch(115f, 43f, 449f, 590f, wash(96f, 110f, 453f, 340f, 0xff915b43.toInt(), 0xffedba86.toInt()))
            arch(78f, 23f, 448f, 590f, wash(40f, 40f, 483f, 441f, 0xff4c342e.toInt(), 0xffab7050.toInt()))
            // Fine incised lines run around the vault like a copperplate architectural study.
            for (i in 1..8) {
                val r = i * 5.5f
                val path = Path().apply {
                    moveTo(78f - r, 580f); lineTo(78f - r, 208f)
                    arcTo(78f - r, 23f - r, 448f + r, 393f + r, 180f, 180f, false)
                    lineTo(448f + r, 580f)
                }
                fill(0x298e7761).apply { style = Paint.Style.STROKE; strokeWidth = .85f }
                c.drawPath(path, ink)
            }
            poly(0x45241919, -20f, 259f, 77f, 335f, 77f, 583f, -20f, 583f)
        }
        fun stillLife(x: Float) {
            c.drawRect(-16f, -16f, 500f, 580f, wash(60f, 30f, 418f, 460f, p[2], p[3]))
            poly(p[1], -20f, 430f, 510f, 379f, 510f, 590f, -20f, 590f)
            c.translate(5*x, 0f)
            repeat(9) { i ->
                val dx = 98f + i * 33; val dy = 134f + (i % 3) * 34
                line(271f, 356f, dx, dy, p[0], 1.8f)
                c.save(); c.rotate(i * 21f - 72, dx, dy)
                c.drawOval(dx-14, dy-38, dx+14, dy+24, fill(blend(p[2], p[0], i / 14f))); c.restore()
            }
            c.drawPath(Path().apply {
                moveTo(246f, 301f); lineTo(295f, 301f); cubicTo(278f, 344f, 355f, 355f, 315f, 424f)
                quadTo(268f, 449f, 223f, 424f); cubicTo(185f, 369f, 256f, 346f, 246f, 301f); close()
            }, wash(215f, 316f, 323f, 387f, p[0], p[3]))
            disc(151f, 420f, 41f, p[1]); disc(191f, 435f, 25f, p[0])
        }
        fun tide(x: Float) {
            disc(317f, 144f, 57f, p[0])
            poly(p[3], 75f, 305f, 270f, 147f, 431f, 312f)
            poly(p[0], 224f, 185f, 270f, 147f, 306f, 184f, 274f, 172f, 256f, 184f, 257f, 175f)
            c.translate(x * 6, 0f)
            for (i in 0..52) {
                val y = 260f + i * 6.4f
                c.drawPath(Path().apply {
                    moveTo(-22f, y); cubicTo(130f, y - 100, 244f, y + 110, 505f, y - 33)
                    lineTo(505f, 600f); lineTo(-22f, 600f); close()
                }, fill(if (i % 4 == 0) p[0] else blend(p[2], p[3], i / 54f)))
            }
        }
        fun theatre(x: Float) {
            c.drawColor(p[3]); c.translate(x * 5, 0f)
            for (i in 0..24) {
                val angle = Math.PI + i * Math.PI / 24
                val ex = (240 + 385 * cos(angle)).toFloat(); val ey = (435 + 385 * sin(angle)).toFloat()
                line(240f, 435f, ex, ey, p[0], if (i % 4 == 0) 3f else .9f)
            }
            for (i in 0..8) {
                val r = 80f + i * 36
                fill(p[1]).apply { style = Paint.Style.STROKE; strokeWidth = 1.6f }
                c.drawArc(240-r, 435-r, 240+r, 435+r, 180f, 180f, false, ink)
            }
            for (i in 0..6) {
                val l = 36f * i
                poly(blend(p[2], p[3], i / 7f), l, 590f, l, 318f + l * .47f, 240f, 444f, 480-l, 318f+l*.47f, 480-l, 590f)
                line(l, 318f+l*.47f, 240f, 444f, p[0])
            }
        }
        fun garden(x: Float) {
            disc(318f, 137f, 74f, p[0])
            for (i in 0..5) {
                hill(blend(p[1], p[3], i / 6f), 280f + i * 46, 142f + i * 63, 349f + i * 35)
            }
            c.translate(x * 5, 0f)
            for (i in 1..6) {
                val l = i * 40f - 62; val t = 274f + (i % 3) * 42
                line(l+20, t, l+20, 590f, p[3], 3f)
                c.drawOval(l, t-58, l+40, t+51, wash(l, t-35, l+40, t+10, p[2], p[3]))
            }
        }
        fun portico(x: Float) {
            c.drawColor(p[0]); c.translate(x * 5, 0f)
            for (i in 6 downTo 0) {
                val a = i * 41f - 46f; val h = 26 + i * 24f
                poly(p[2], a, h, a+57, h+25, a+57, 575f, a, 575f)
                poly(p[3], a+57, h+25, a+78, h+7, a+78, 574f, a+57, 575f)
                poly(p[1], a, h, a+21, h-18, a+78, h+7, a+57, h+25)
            }
            poly(0x4f1b211c, -20f, 349f, 500f, 188f, 500f, 284f, -20f, 488f)
        }
        fun balance(x: Float) {
            c.drawColor(p[0]); disc(158f, 192f, 105f, p[1]); c.translate(x*6, 0f)
            c.drawRoundRect(209f, 138f, 362f, 434f, 78f, 78f, fill(p[2]))
            c.drawRect(84f, 300f, 315f, 478f, fill(p[3]))
            repeat(27) { line(85f + it*8, 303f, 85f + it*8, 477f, p[1], 1f) }
            disc(311f, 444f, 49f, p[1])
        }

        fun rain(x:Float,city:Boolean) {
            val random=Random(if(city) 38 else 641)
            c.drawRect(-16f,-18f,515f,585f,wash(240f,0f,232f,481f,p[3],p[1]))
            if(city) {
                repeat(30) { i->
                    val left=18f*i-19
                    val high=random.nextInt(79,316).toFloat()
                    c.drawRect(left,high,left+24,433f,fill(blend(p[3],p[2],random.nextFloat()*.8f)))
                    repeat(14) { j ->
                        if(random.nextFloat()<.35f) line(left+4,high+j*8+6,left+13,high+j*8+6,if(j%3==0)p[0] else p[1],2f)
                    }
                }
                c.drawRect(-16f,389f,516f,585f,wash(207f,381f,227f,528f,p[2],p[3]))
                repeat(260) {
                    val a=random.nextInt(0,480).toFloat()
                    val b=random.nextInt(390,577).toFloat()
                    line(a,b,a+random.nextInt(2,22),b,blend(if(a>260)p[1] else p[0],p[3],random.nextFloat()*.7f),.65f)
                }
            } else {
                repeat(6) { hill(blend(p[2],p[3],it*.18f),319f+43*it,119f+57*it,294f+36*it) }
                c.translate(3*x,0f)
                line(94f,-16f,94f,582f,p[3],15f)
                line(414f,-16f,414f,582f,p[3],12f)
                line(-18f,401f,518f,401f,p[3],15f)
            }
            c.translate(x*4,0f)
            repeat(267) {
                val a=random.nextFloat()*510-15
                val b=random.nextFloat()*580-10
                val r=random.nextFloat()*2+.35f
                c.drawOval(a-r,b-r*2,a+r,b+r,fill(0x36213542))
                line(a,b,a+2*r,b-r*random.nextFloat()*14,0x52c4d5d6,r*.66f)
                disc(a,b+r*.26f,r*.59f,0x89e0ebdc.toInt())
            }
        }

        fun readingRoom(x:Float) {
            c.drawColor(p[3])
            val random=Random(916)
            for(i in 0..5) {
                val shelf=65f+i*91
                var a=-14f
                while(a<505) {
                    val w=random.nextInt(7,22)
                    val top=shelf-random.nextInt(44,85)
                    val color=blend(p[2],if(random.nextBoolean())p[1] else p[3],random.nextFloat())
                    c.drawRect(a,top,a+w-1,shelf,wash(a,top,a+w,top,color,p[3]))
                    if(random.nextBoolean()) {
                        line(a+1,top+8,a+w-3,top+8,p[1])
                        line(a+1,shelf-6,a+w-3,shelf-6,p[1])
                    }
                    a+=w
                }
                line(-20f,shelf,520f,shelf,p[2],5f)
                line(-20f,shelf+4,520f,shelf+4,p[1],1f)
            }
            c.drawRect(-20f,-20f,520f,580f,wash(60f,175f,376f,416f,0xb5141320.toInt(),0x7517101d))
            c.translate(7*x,0f)
            c.drawRect(-20f,466f,520f,590f,wash(245f,457f,229f,585f,p[2],p[3]))
            fill(p[0]).shader=RadialGradient(313f,353f,180f,0x96e6a652.toInt(),0x00c49b5b,Shader.TileMode.CLAMP)
            c.drawCircle(313f,353f,180f,ink)
            line(312f,307f,312f,479f,p[0],5f)
            c.drawOval(258f,469f,366f,486f,fill(p[3]))
            poly(p[0],267f,266f,357f,266f,393f,351f,231f,351f)
            poly(0x4e995228,267f,266f,296f,266f,285f,351f,231f,351f)
            for (i in 0..2) {
                val left=67f+i*7;val b=487f-16*i
                c.drawRoundRect(left,b-14,left+136,b,4f,4f,fill(p[3]))
                line(left+14,b-7,left+132,b-7,blend(p[1],p[0],i*.23f),8f)
            }
        }

        fun dunes(x:Float) {
            c.drawRect(-20f,-20f,520f,580f,wash(160f,-40f,371f,352f,p[2],p[0]))
            disc(327f,197f,61f,p[0])
            for(i in 0..4) {
                c.translate(x*.9f,0f)
                val y=248f+64f*i; val a=if(i%2==0) 319f else 161f
                val light=blend(p[1],p[2],i*.15f)
                val dark=blend(p[2],p[3],i*.21f)
                c.drawPath(Path().apply {
                    moveTo(-20f,y+50);cubicTo(160f,y+88,a-54,y-18,a,y)
                    cubicTo(a+30,y+16,401f,y+75,510f,y+52);lineTo(510f,590f);lineTo(-20f,590f);close()
                },wash(a,y,a-25,y+98,light,dark))
                c.drawPath(Path().apply {
                    moveTo(a,y);cubicTo(a+30,y+16,401f,y+75,510f,y+52)
                    lineTo(510f,590f);lineTo(-8f,590f);quadTo(a+44,y+28,a,y);close()
                },fill(dark))
            }
        }

        fun peaks(x:Float,inkWash:Boolean) {
            val random=Random(318)
            c.drawRect(-30f,-30f,510f,590f,wash(95f,-15f,325f,321f,if(inkWash)p[0] else p[2],p[0]))
            disc(323f,159f,if(inkWash)29f else 53f,if(inkWash)p[1] else p[0])
            for(i in 0..3) {
                val y=287f+76*i; val color=blend(p[2],p[3],.27f*i)
                c.translate(x*1.6f,0f)
                val path=Path().apply {moveTo(-35f,590f)}
                repeat(145) { j ->
                    val a=j*4f-30
                    val b=y+sin(a/57+i*3)*56f+sin(a/14+i)*14+random.nextFloat()*7
                    path.lineTo(a,b)
                }
                path.lineTo(512f,590f);path.close()
                c.drawPath(path,wash(280f,y-30,282f,y+98,color,if(i==3)p[3] else blend(color,p[0],.6f)))
                if(i==0 && !inkWash) {
                    poly(p[2],100f,348f,242f,165f,415f,350f)
                    poly(p[3],242f,165f,268f,260f,240f,248f,280f,331f,415f,350f)
                    poly(p[0],176f,250f,242f,165f,307f,235f,255f,207f,244f,227f,233f,215f,208f,248f,210f,225f)
                }
            }
            if(inkWash) {
                c.drawRect(379f,100f,397f,133f,fill(p[1]))
                line(383f,106f,393f,106f,p[0],1f)
                line(389f,108f,389f,126f,p[0],2f)
            }
        }

        fun branch(x:Float) {
            c.drawRect(-30f,-30f,510f,590f,wash(119f,36f,368f,512f,p[3],p[2]))
            c.translate(x*5,0f)
            val rng=Random(134)
            repeat(4) { k->
                c.save()
                c.rotate(-32f+20*k,228f,560f)
                val top=96f+42*(k%2)
                val stem=Path().apply {moveTo(228f,600f);quadTo(219f,326f,277f,top)}
                fill(p[1]).apply {style=Paint.Style.STROKE;strokeWidth=1.7f};c.drawPath(stem,ink)
                for(i in 1..8) {
                    val b=top+43*i;val a=225f+53f*(1-i/11f).pow(2)
                    val sign=if(i%2==0)1 else -1
                    val u=a+sign*(39+rng.nextFloat()*49);val v=b-rng.nextFloat()*55-24
                    val leaf=Path().apply {
                        moveTo(a,b);quadTo(a+sign*18,v-21,u,v);quadTo(u-sign*5,b+5,a,b);close()
                    }
                    c.drawPath(leaf,wash(a,b,u,v,blend(p[2],p[3],.28f),blend(p[1],p[0],rng.nextFloat()*.7f)))
                    line(a,b,u,v,0x72c7c18b,.9f)
                }
                c.restore()
            }
        }
        fun stars(x:Float) {
            val rng=Random(2502)
            c.drawRect(-16f,-10f,515f,590f,wash(110f,5f,380f,470f,p[3],p[2]))
            repeat(550) {disc(rng.nextFloat()*510-14,rng.nextFloat()*590-14,.25f+rng.nextFloat()*.9f,blend(p[0],p[3],rng.nextFloat()*.84f))}
            c.translate(x*5,0f)
            c.save();c.rotate(-19f,283f,279f)
            repeat(7) {
                val r=85f+it*26
                fill(0x88debe80.toInt()).apply {style=Paint.Style.STROKE;strokeWidth=if(it==5)2f else .65f}
                c.drawCircle(283f,279f,r,ink)
            }
            for(i in -3..3) {
                val w=21f+i*63
                fill(0x7abf9f68).apply {style=Paint.Style.STROKE;strokeWidth=.75f}
                c.drawOval(283-abs(w),64f,283+abs(w),494f,ink)
            }
            line(27f,279f,538f,279f,p[1])
            c.restore()
            val dots=listOf(52f to 307f,110f to 232f,186f to 286f,250f to 175f,333f to 228f,405f to 137f)
            dots.zipWithNext().forEach { (a,b)->line(a.first,a.second,b.first,b.second,p[0],1.2f) }
            dots.forEach {disc(it.first,it.second,3.6f,p[0])}
            disc(297f,337f,41f,p[0]);disc(314f,326f,40f,p[3])
        }
        fun sunlight(x:Float) {
            c.drawRect(-24f,-14f,510f,590f,wash(12f,42f,453f,547f,p[0],p[1]))
            c.translate(x*5,0f)
            repeat(5) {i->
                val l=i*115f-190
                poly(0x5c75462a,l,-18f,l+40,-18f,l+372,590f,l+332,590f)
            }
            repeat(3) {i->
                val h=90+i*210f
                poly(0x40603c24,-18f,h,542f,h-94,542f,h-72,-18f,h+22)
            }
            poly(p[2],-21f,452f,520f,400f,520f,595f,-21f,595f)
            c.drawOval(228f,426f,465f,475f,fill(0x735b3729))
            c.drawOval(194f,335f,321f,458f,wash(194f,364f,315f,382f,p[0],p[3]))
            c.drawRect(230f,291f,284f,365f,wash(230f,307f,284f,316f,p[0],p[2]))
            c.drawOval(230f,281f,284f,303f,fill(p[3]))
            repeat(7) {i->
                val a=157f+i*32;val b=115f+(i%3)*35
                line(254f,293f,a,b,p[3],1.1f)
                disc(a,b,13f,p[0]);disc(a,b,4f,p[1])
            }
        }
        fun railway(x:Float) {
            c.drawRect(-20f,-20f,520f,590f,wash(120f,38f,355f,285f,p[1],p[0]))
            disc(312f,217f,39f,p[0])
            hill(p[2],279f,278f,200f);hill(p[3],330f,260f,284f)
            c.drawRect(-20f,319f,520f,590f,wash(170f,316f,298f,449f,p[2],p[3]))
            val rng=Random(36)
            repeat(140) {
                val a=249+rng.nextFloat()*117;val b=319+rng.nextFloat()*124
                line(a,b,a+rng.nextFloat()*26,b,blend(p[0],p[2],rng.nextFloat()),.85f)
            }
            c.translate(x*6,0f)
            line(93f,113f,93f,551f,p[3],9f);line(72f,144f,114f,144f,p[3],4f)
            line(-20f,140f,520f,205f,p[3],1.4f)
            c.drawPath(Path().apply {
                fillType=Path.FillType.EVEN_ODD
                addRect(-28f,-28f,528f,590f,Path.Direction.CW)
                addRoundRect(37f,37f,443f,467f,80f,80f,Path.Direction.CW)
            },fill(p[3]))
            fill(p[1]).apply {style=Paint.Style.STROKE;strokeWidth=2f}
            c.drawRoundRect(31f,31f,449f,473f,83f,83f,ink)
        }
        fun boulevard(x: Float) {
            c.drawRect(-20f, -20f, 510f, 585f, wash(240f, 70f, 240f, 390f, p[2], p[1]))
            disc(289f, 202f, 51f, p[0])
            c.translate(x*6, 0f)
            for (i in 8 downTo 0) {
                val l = i * 29f - 18; val h = 107f + i * 27
                poly(blend(p[3], p[2], i/11f), l-24, h, l+39, h+26, l+39, 397f-i*3, l-24, 431f-i*3)
                poly(blend(p[3], p[1], i/12f), 508-l, h+43, 451-l, h+67, 451-l, 390f-i*3, 508-l, 436f-i*3)
            }
            poly(p[3], -20f, 430f, 251f, 359f, 510f, 422f, 510f, 590f, -20f, 590f)
            repeat(6) { line(248f, 360f, -126f + it*155, 580f, p[2], 1.3f) }
        }
    }
}
