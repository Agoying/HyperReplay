package com.hyperreplay;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;

import com.hyperreplay.core.Prefs;

public class App extends Application {
    private static App instance;
    private Prefs prefs;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        prefs = new Prefs(this);
    }

    public static App get() {
        return instance;
    }

    public static Context ctx() {
        return instance;
    }

    public Prefs prefs() {
        return prefs;
    }
}
