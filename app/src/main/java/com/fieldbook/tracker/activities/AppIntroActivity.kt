package com.fieldbook.tracker.activities

import android.graphics.Color
import android.os.Bundle
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.fieldbook.tracker.R
import com.fieldbook.tracker.fragments.GallerySlideFragment
import com.fieldbook.tracker.fragments.OptionalSetupFragment
import com.fieldbook.tracker.fragments.RequiredSetupPolicyFragment
import com.fieldbook.tracker.utilities.InsetHandler
import com.github.appintro.AppIntro
import com.github.appintro.AppIntroFragment.Companion.createInstance

class AppIntroActivity : AppIntro() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // keep the slides and their buttons clear of the navigation bar. The color is set here
        // instead of on each slide so it still reaches the edges of the screen
        findViewById<View>(com.github.appintro.R.id.background).let { root ->
            root.setBackgroundResource(R.color.main_primary_transparent)
            InsetHandler.setupStandardInsets(root)
        }

        // field book info 1
        addSlide(
            createInstance(
                getString(R.string.app_intro_intro_title_slide1),
                getString(R.string.app_intro_intro_summary_slide1),
                R.drawable.field_book_intro_icon,
                android.R.color.transparent,
                R.color.main_color_text_dark,
                R.color.main_color_text_dark,
            )
        )

        // gallery slide
        addSlide(GallerySlideFragment.newInstance())

        // required setup slide
        addSlide(
            RequiredSetupPolicyFragment.newInstance(
                getString(R.string.app_intro_required_setup_title),
                getString(R.string.app_intro_required_setup_summary)
            )
        )

        // optional setup slide
        addSlide(
            OptionalSetupFragment.newInstance(
                getString(R.string.app_intro_required_optional_title),
                getString(R.string.app_intro_required_optional_summary)
            )
        )

        isSkipButtonEnabled = false

        setNextArrowColor(ContextCompat.getColor(this, R.color.main_primary_dark))
        setIndicatorColor(
            ContextCompat.getColor(this, R.color.main_primary_dark),
            ContextCompat.getColor(this, R.color.main_primary_transparent)
        )
        setColorDoneText(Color.BLACK)
    }

    override fun onDonePressed(currentFragment: Fragment?) {
        super.onDonePressed(currentFragment)
        setResult(RESULT_OK)
        finish()
    }
}