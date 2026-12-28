import com.fieldbook.tracker.devices.camera.GoProApi.GoProImage
import com.fieldbook.tracker.devices.camera.GoProMediaSelector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Covers how the file a GoPro capture produced is picked out of the camera's media list, and the
 * name it is saved under. A wrong pick files the wrong name against a plot without any error, and
 * the edge cases (chaptered recordings, mixed cards, wrapped numbering) are hard to stage in the
 * field, so they are pinned down here.
 */
class GoProMediaSelectorTest {

    private fun file(
        name: String,
        created: Long = 0L,
        dir: String = "100GOPRO",
        serial: String? = null
    ) = GoProImage(
        dir, name, created, created, 0L, "http://10.5.5.9:8080/videos/DCIM/$dir/$name", serial
    )

    private fun GoProImage?.path() = this?.let { "${it.fileDir}/${it.fileName}" }

    /**
     * Recording region
     */
    @Test
    fun singleRecordingIsReturned() {

        val latest = GoProMediaSelector.latestRecording(listOf(file("GX010001.MP4", created = 100)))

        assertEquals("100GOPRO/GX010001.MP4", latest.path())
    }

    @Test
    fun chapteredRecordingReturnsFirstChapter() {

        val media = listOf(
            file("GX010001.MP4", created = 100),
            file("GX020001.MP4", created = 200),
            file("GX030001.MP4", created = 300)
        )

        assertEquals("100GOPRO/GX010001.MP4", GoProMediaSelector.latestRecording(media).path())
    }

    /**
     * The later chapters must point back at the recording already saved, otherwise the poller
     * would file a second observation for chapter two.
     */
    @Test
    fun laterChapterIsNotANewRecording() {

        val first = GoProMediaSelector.latestRecording(listOf(file("GX010001.MP4", created = 100)))

        val afterSecondChapter = GoProMediaSelector.latestRecording(
            listOf(file("GX010001.MP4", created = 100), file("GX020001.MP4", created = 200))
        )

        assertEquals(first?.url, afterSecondChapter?.url)
    }

    @Test
    fun chapterOfNewerRecordingBeatsHigherChapterOfOlderOne() {

        val media = listOf(
            file("GX010001.MP4", created = 100),
            file("GX020001.MP4", created = 200),
            file("GX010002.MP4", created = 300)
        )

        assertEquals("100GOPRO/GX010002.MP4", GoProMediaSelector.latestRecording(media).path())
    }

    /**
     * Numbering restarts in a new folder once it wraps, so the newest recording can carry the
     * lowest number on the card.
     */
    @Test
    fun newestByTimeWinsOverHighestNumber() {

        val media = listOf(
            file("GX019999.MP4", created = 100, dir = "100GOPRO"),
            file("GX010001.MP4", created = 200, dir = "101GOPRO")
        )

        assertEquals("101GOPRO/GX010001.MP4", GoProMediaSelector.latestRecording(media).path())
    }

    @Test
    fun chaptersAreGroupedWithinTheirFolder() {

        val media = listOf(
            file("GX010001.MP4", created = 100, dir = "100GOPRO"),
            file("GX010001.MP4", created = 200, dir = "101GOPRO"),
            file("GX020001.MP4", created = 300, dir = "101GOPRO")
        )

        assertEquals("101GOPRO/GX010001.MP4", GoProMediaSelector.latestRecording(media).path())
    }

    @Test
    fun sameTimestampFallsBackToRecordingNumber() {

        val media = listOf(
            file("GX010002.MP4", created = 100),
            file("GX010001.MP4", created = 100)
        )

        assertEquals("100GOPRO/GX010002.MP4", GoProMediaSelector.latestRecording(media).path())
    }

    @Test
    fun avcAndLowerCaseNamesAreRecognised() {

        val latest = GoProMediaSelector.latestRecording(listOf(file("gh010003.mp4", created = 100)))

        assertEquals("100GOPRO/gh010003.mp4", latest.path())
    }

    @Test
    fun photosAreIgnoredWhenRecording() {

        val media = listOf(
            file("GX010001.MP4", created = 100),
            file("GOPR0005.JPG", created = 999)
        )

        assertEquals("100GOPRO/GX010001.MP4", GoProMediaSelector.latestRecording(media).path())
    }

    @Test
    fun noRecordingReturnsNull() {

        assertNull(GoProMediaSelector.latestRecording(listOf(file("GOPR0001.JPG"))))

        assertNull(GoProMediaSelector.latestRecording(emptyList()))
    }

    /**
     * Photo region
     */
    @Test
    fun newestPhotoByTimeIsReturned() {

        val media = listOf(
            file("GOPR0009.JPG", created = 100),
            file("GOPR0001.JPG", created = 300, dir = "101GOPRO"),
            file("GOPR0005.JPG", created = 200)
        )

        assertEquals("101GOPRO/GOPR0001.JPG", GoProMediaSelector.latestPhoto(media).path())
    }

    /**
     * The camera clock only has second resolution, so photos taken within one second are told
     * apart by their number.
     */
    @Test
    fun sameSecondPhotosFallBackToNumber() {

        val media = listOf(file("GOPR0001.JPG"), file("GOPR0003.JPG"), file("GOPR0002.JPG"))

        assertEquals("100GOPRO/GOPR0003.JPG", GoProMediaSelector.latestPhoto(media).path())
    }

    /**
     * A RAW capture writes a .GPR next to the .JPG with the same number and time. Copying it
     * would save a RAW file under a .jpg name.
     */
    @Test
    fun rawFilesAreIgnored() {

        val media = listOf(
            file("GOPR0004.GPR", created = 100),
            file("GOPR0004.JPG", created = 100)
        )

        assertEquals("100GOPRO/GOPR0004.JPG", GoProMediaSelector.latestPhoto(media).path())
    }

    /**
     * A video name's chapter prefix outnumbers every photo name, which used to make any video on
     * the card the "new photo".
     */
    @Test
    fun videosAreIgnoredWhenTakingPhotos() {

        val media = listOf(
            file("GX010001.MP4"),
            file("GOPR0005.JPG"),
            file("GS010002.360")
        )

        assertEquals("100GOPRO/GOPR0005.JPG", GoProMediaSelector.latestPhoto(media).path())
    }

    @Test
    fun noPhotoReturnsNull() {

        assertNull(GoProMediaSelector.latestPhoto(listOf(file("GX010001.MP4"))))

        assertNull(GoProMediaSelector.latestPhoto(emptyList()))
    }

    @Test
    fun latestFollowsTheCaptureMode() {

        val media = listOf(file("GOPR0005.JPG", created = 200), file("GX010001.MP4", created = 100))

        assertEquals("100GOPRO/GX010001.MP4", GoProMediaSelector.latest(media, video = true).path())

        assertEquals("100GOPRO/GOPR0005.JPG", GoProMediaSelector.latest(media, video = false).path())
    }

    /**
     * New file region
     */
    private fun urls(vararg media: GoProImage) = media.map { it.url }.toSet()

    /**
     * A camera whose clock went back after a battery swap dates its new files before the ones
     * already on the card, so newest by time alone would file an old photo.
     */
    @Test
    fun newestPicksTheFileNotOnTheCardBefore() {

        val old = file("GOPR0009.JPG", created = 300)
        val taken = file("GOPR0010.JPG", created = 100)

        assertEquals(
            "100GOPRO/GOPR0010.JPG",
            GoProMediaSelector.newest(listOf(old, taken), urls(old), video = false).path()
        )
    }

    /**
     * A busy flag raised by something other than a capture, e.g. a settings change on the camera,
     * must not file whatever was already on the card.
     */
    @Test
    fun nothingNewReturnsNull() {

        val photo = file("GOPR0009.JPG", created = 300)
        val video = file("GX010001.MP4", created = 200)

        assertNull(GoProMediaSelector.newest(listOf(photo, video), urls(photo, video), video = false))

        assertNull(GoProMediaSelector.newest(listOf(photo, video), urls(photo, video), video = true))
    }

    @Test
    fun newPhotoDoesNotFileAnOldRecording() {

        val old = file("GX010001.MP4", created = 100)

        val media = listOf(old, file("GOPR0005.JPG", created = 200))

        assertNull(GoProMediaSelector.newest(media, urls(old), video = true))
    }

    /**
     * A session that connected part way through a long recording already lists its first chapter,
     * the recording is still named after it.
     */
    @Test
    fun recordingKeepsItsFirstChapterWhenThatWasAlreadyListed() {

        val first = file("GX010001.MP4", created = 100)

        val media = listOf(first, file("GX020001.MP4", created = 200))

        assertEquals(
            "100GOPRO/GX010001.MP4",
            GoProMediaSelector.newest(media, urls(first), video = true).path()
        )
    }

    @Test
    fun withoutAnEarlierListingNewestFallsBackToTheNewestFile() {

        val media = listOf(file("GOPR0001.JPG", created = 100), file("GOPR0002.JPG", created = 200))

        assertEquals(
            "100GOPRO/GOPR0002.JPG",
            GoProMediaSelector.newest(media, emptySet(), video = false).path()
        )
    }

    /**
     * The camera's own button can be pressed again before the session looks at the card, and each
     * of those photos needs an observation.
     */
    @Test
    fun allNewReturnsEveryNewPhotoOldestFirst() {

        val old = file("GOPR0001.JPG", created = 100)

        val media = listOf(
            file("GOPR0003.JPG", created = 300),
            old,
            file("GOPR0002.JPG", created = 200),
            file("GX010004.MP4", created = 400)
        )

        assertEquals(
            listOf("100GOPRO/GOPR0002.JPG", "100GOPRO/GOPR0003.JPG"),
            GoProMediaSelector.allNew(media, urls(old), video = false).map { it.path() }
        )
    }

    @Test
    fun allNewReturnsEachNewRecordingOnceByItsFirstChapter() {

        val old = file("GX010001.MP4", created = 100)

        val media = listOf(
            old,
            file("GX010002.MP4", created = 200),
            file("GX020002.MP4", created = 300),
            file("GX010003.MP4", created = 400),
            file("GOPR0004.JPG", created = 500)
        )

        assertEquals(
            listOf("100GOPRO/GX010002.MP4", "100GOPRO/GX010003.MP4"),
            GoProMediaSelector.allNew(media, urls(old), video = true).map { it.path() }
        )
    }

    @Test
    fun allNewIsEmptyWhenEverythingWasListed() {

        val photo = file("GOPR0001.JPG", created = 100)
        val video = file("GX010002.MP4", created = 200)

        val media = listOf(photo, video)

        assertEquals(emptyList<GoProImage>(), GoProMediaSelector.allNew(media, urls(photo, video), video = false))

        assertEquals(emptyList<GoProImage>(), GoProMediaSelector.allNew(media, urls(photo, video), video = true))
    }

    /**
     * Saved name region
     */
    @Test
    fun observationNameIsPrefixedWithSerial() {

        val image = file("GX010001.MP4", serial = "C3501324500711")

        assertEquals("C3501324500711/GX010001.MP4", image.observationName)
    }

    @Test
    fun observationNameFallsBackToFileNameWithoutSerial() {

        assertEquals("GOPR0001.JPG", file("GOPR0001.JPG").observationName)
    }
}
