package com.ecut.campus;

import android.content.Context;
import android.content.SharedPreferences;

import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 验证学校选择与真实门户登录标记共同控制地图访问。 */
public class CampusMapAccessTest {
    private Context context;
    private SharedPreferences preferences;

    @Before
    public void setUp() {
        context = mock(Context.class);
        preferences = mock(SharedPreferences.class);
        when(context.getApplicationContext()).thenReturn(context);
        when(context.getSharedPreferences(anyString(), anyInt())).thenReturn(preferences);
    }

    @Test
    public void choosingEcutWithoutLoginDoesNotUnlockMaps() {
        when(preferences.getString("school_id", "")).thenReturn("ecut");
        assertFalse(Schools.canViewCampusMaps(context));
    }

    @Test
    public void firstLaunchDefaultDoesNotUnlockMaps() {
        when(preferences.getString("school_id", "")).thenReturn("");
        assertFalse(Schools.canViewCampusMaps(context));
    }

    @Test
    public void ecutPortalLoginUnlocksOfflineMaps() {
        when(preferences.getString("school_id", "")).thenReturn("ecut");
        when(preferences.getBoolean("portal_session_ready", false)).thenReturn(true);
        assertTrue(Schools.canViewCampusMaps(context));
        // 已确认过的登录身份在离线时无需访问门户；重新登录提示不影响离线读图。
        when(preferences.getBoolean("session_expired", false)).thenReturn(true);
        assertTrue(Schools.canViewCampusMaps(context));
    }

    @Test
    public void otherCustomAndUnknownSchoolsStayBlockedEvenWithSession() {
        when(preferences.getBoolean("portal_session_ready", false)).thenReturn(true);
        for (String school : new String[]{"nju", "custom", "unknown-school"}) {
            when(preferences.getString("school_id", "")).thenReturn(school);
            assertFalse(school, Schools.canViewCampusMaps(context));
        }
    }

    @Test
    public void legacyEcutLoginWorksButClearingLoginRevokesAccess() {
        when(preferences.getString("school_id", "")).thenReturn("");
        when(preferences.getBoolean("portal_session_ready", false)).thenReturn(true);
        assertTrue(Schools.canViewCampusMaps(context));
        when(preferences.getBoolean("portal_session_ready", false)).thenReturn(false);
        assertFalse(Schools.canViewCampusMaps(context));
    }
}
