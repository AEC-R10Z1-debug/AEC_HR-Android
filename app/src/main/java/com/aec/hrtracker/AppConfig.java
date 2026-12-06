package com.aec.hrtracker;

public final class AppConfig {
    private AppConfig() {}

    public static final String WEB_APP_URL = "https://aec-r10z1-debug.github.io/AEC_HR_R10Z1/";
    public static final String SUPABASE_LOGS_URL = "https://gkabbngpbnuiuvwufcnv.supabase.co/rest/v1/location_logs";
    public static final String SUPABASE_KEY = "sb_publishable_RwVarnVQs2pamXLhpEj1ww_TAPt8amb";

    public static final String PREFS_NAME = "aec_tracker_prefs";
    public static final String KEY_TRACKING_ACTIVE = "tracking_active";
    public static final String KEY_EMP_CODE = "emp_code";
    public static final String KEY_EMP_NAME = "emp_name";
    public static final String KEY_LAST_SENT_ISO = "last_sent_iso";
}
