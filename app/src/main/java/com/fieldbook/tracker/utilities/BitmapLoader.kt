package com.fieldbook.tracker.utilities

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Point
import android.graphics.RectF
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import com.fieldbook.tracker.R
import com.fieldbook.tracker.views.CropImageView
import java.io.IOException
import kotlin.math.max
import kotlin.math.min

/**
 * Uses functions from android documentation:
 * https://developer.android.com/topic/performance/graphics/load-bitmap
 *
 * This class is used to load bitmaps from a uri, and resize them to a thumbnail size.
 * In the case of internal cameras, the thumbnail is loaded directly from the uri using the
 * content provider. In the case of external cameras, the bitmap is loaded from the uri, resized,
 * and returned.
 */
class BitmapLoader {

    companion object {

        private const val TAG = "BitmapLoader"

        private fun resizeBitmap(bitmap: Bitmap, width: Int, height: Int): Bitmap {
            return Bitmap.createScaledBitmap(bitmap, width, height, false)
        }

        private fun calculateInSampleSize(options: BitmapFactory.Options, reqWidth: Int, reqHeight: Int): Int {
            // Raw height and width of image
            val (height: Int, width: Int) = options.run { outHeight to outWidth }
            var inSampleSize = 1

            if (height > reqHeight || width > reqWidth) {

                val halfHeight: Int = height / 2
                val halfWidth: Int = width / 2

                // Calculate the largest inSampleSize value that is a power of 2 and keeps both
                // height and width larger than the requested height and width.
                while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
                    inSampleSize *= 2
                }
            }

            return inSampleSize
        }

        fun getPreview(context: Context, uri: String?, orientation: Int = Configuration.ORIENTATION_PORTRAIT): Bitmap? {


            return if (orientation == Configuration.ORIENTATION_LANDSCAPE) {

                //get thumbnail size from camera dimension resources
                val thumbnailWidth = context.resources.getDimensionPixelSize(R.dimen.camera_preview_landscape_width)
                val thumbnailHeight = context.resources.getDimensionPixelSize(R.dimen.camera_preview_landscape_height)

                getSampledPreview(context, uri, thumbnailWidth, thumbnailHeight)

            } else {

                //get thumbnail size from camera dimension resources
                val thumbnailWidth = context.resources.getDimensionPixelSize(R.dimen.camera_preview_portrait_width)
                val thumbnailHeight = context.resources.getDimensionPixelSize(R.dimen.camera_preview_portrait_height)

                DocumentsContract.getDocumentThumbnail(
                    context.contentResolver,
                    Uri.parse(uri), Point(thumbnailWidth, thumbnailHeight), null
                )
            }
        }

        private fun getSampledPreview(context: Context, uri: String?, reqWidth: Int, reqHeight: Int): Bitmap {

            return BitmapFactory.Options().run {

                //first decode the bitmap stream to read its size
                inJustDecodeBounds = true

                context.contentResolver.openInputStream(Uri.parse(uri))?.use { inputStream ->
                    BitmapFactory.decodeStream(inputStream, null, this)
                }

                inSampleSize = calculateInSampleSize(this, reqWidth, reqHeight)

                inJustDecodeBounds = false

                context.contentResolver.openInputStream(Uri.parse(uri))?.use { inputStream ->
                    BitmapFactory.decodeStream(inputStream, null, this)
                } ?: Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
            }
        }

        /**
         * Loads an image the way up it was taken. BitmapFactory ignores the rotation stored in the
         * file, which depends on how the device was held, so it is applied here.
         * @return null if the image can't be read
         */
        fun loadUpright(context: Context, imageUri: Uri): Bitmap? {

            val bitmap = context.contentResolver.openInputStream(imageUri)?.use {
                BitmapFactory.decodeStream(it)
            } ?: return null

            val exif = try {
                context.contentResolver.openInputStream(imageUri)?.use { ExifInterface(it) }
            } catch (e: Exception) {
                Log.w(TAG, "Could not read the rotation of $imageUri", e)
                null
            }

            val degrees = exif?.rotationDegrees ?: 0
            val flipped = exif?.isFlipped ?: false

            if (degrees == 0 && !flipped) return bitmap

            val matrix = Matrix().apply {
                if (flipped) postScale(-1f, 1f)
                postRotate(degrees.toFloat())
            }

            return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }

        /**
         * @param rectCoordinates normalized to the upright image, see [loadUpright]
         */
        fun cropBitmap(context: Context?, imageUri: Uri, rectCoordinates: String): Bitmap {

            //keep the whole image if the coordinates can't be read
            val rect = CropImageView.parseRectCoordinates(rectCoordinates) ?: RectF(0f, 0f, 1f, 1f).also {
                Log.w(TAG, "Could not read crop coordinates: $rectCoordinates")
            }

            //load bmp from uri
            val bmp = context?.let { loadUpright(it, imageUri) }
                ?: throw IOException("Could not read image $imageUri")

            val w = bmp.width
            val h = bmp.height

            //convert normalized coordinates to relative image coordinates,
            //ordering corners in case the handles crossed
            val rtlx = min(max((min(rect.left, rect.right) * w).toInt(), 0), w - 1)
            val rtly = min(max((min(rect.top, rect.bottom) * h).toInt(), 0), h - 1)
            val rblx = min(max((max(rect.left, rect.right) * w).toInt(), 0), w)
            val rbly = min(max((max(rect.top, rect.bottom) * h).toInt(), 0), h)

            //ensure a non-empty crop that stays within the bitmap bounds
            val iw = min(max(rblx - rtlx, 1), w - rtlx)
            val ih = min(max(rbly - rtly, 1), h - rtly)

            //crop bmp
            val croppedBmp = Bitmap.createBitmap(bmp, rtlx, rtly, iw, ih)

            return croppedBmp
        }
    }
}