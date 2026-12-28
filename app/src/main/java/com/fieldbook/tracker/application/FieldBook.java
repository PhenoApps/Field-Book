package com.fieldbook.tracker.application;

import androidx.multidex.MultiDexApplication;

import com.fieldbook.tracker.BuildConfig;
import com.fieldbook.tracker.storage.StorageTreeUtil;
import com.fieldbook.tracker.utilities.LogcatRecorder;

import dagger.hilt.android.HiltAndroidApp;

@HiltAndroidApp
public class FieldBook extends MultiDexApplication {

    public FieldBook() {
        if (BuildConfig.DEBUG) {
            //StrictMode.enableDefaults();
            //un-comment to enable strict warnings in logcat
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();

        //drop any persisted single-document grants so the storage tree is the only persisted uri
        StorageTreeUtil.INSTANCE.releaseNonTreePermissions(this);

        //must run after the release above, resuming can read the storage root
        LogcatRecorder.INSTANCE.resume(this);
    }
}
