package studio.aurelia

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import studio.aurelia.art.Printmaker
import studio.aurelia.domain.collection

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[26,34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WallpaperRenderTest {
    @Test fun everyBundledPlateRendersOpaqueAndDistinctAtPhoneAndThumbnailSizes() {
        for((width,height) in listOf(320 to 700,180 to 220)) {
            val signatures=mutableSetOf<List<Int>>()
            collection.forEach {plate->
                val image=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
                Printmaker.draw(Canvas(image),width.toFloat(),height.toFloat(),plate)
                val pixels=IntArray(width*height)
                image.getPixels(pixels,0,width,0,0,width,height)
                assertTrue("${plate.id} has transparent edges",pixels.all {Color.alpha(it)==255})
                val sample=pixels.filterIndexed {i,_->i%97==0}
                assertTrue("${plate.id} is blank",sample.toSet().size>20)
                assertTrue("${plate.id} duplicates another plate",signatures.add(sample))
                Printmaker.draw(Canvas(image),width.toFloat(),height.toFloat(),plate,.6f,-.6f)
                assertEquals(255,Color.alpha(image.getPixel(width/2,height/2)))
                image.recycle()
            }
            assertEquals(18,signatures.size)
        }
    }
}
