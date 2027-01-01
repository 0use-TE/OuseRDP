package io.github.ouse.ouserdp;

import android.app.Application;
import android.view.KeyEvent;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.view.MotionEvent;
import com.iiordanov.bVNC.KeyboardRules;
import java.io.ByteArrayInputStream;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(application=Application.class, sdk=28)
public class ClientInteractionTest {
    @Test public void detectorCanOpenAndRestoreWithoutAccessibility() {
        var controller = Robolectric.buildActivity(KeyboardActivity.class).setup();
        controller.recreate();
        assertNotNull(controller.get().getWindow().getDecorView());
        controller.pause().stop().destroy();
    }

    @Test public void mappingsAreOptInAndSeparateByScanCode() {
        var rules = KeyboardRules.prefs(RuntimeEnvironment.getApplication());
        var a = new KeyEvent(0,1,0,0,0,0,1,111);
        var b = new KeyEvent(0,1,0,0,0,0,1,112);
        rules.edit().clear().putInt(KeyboardRules.id(a),KeyEvent.KEYCODE_F5).apply();
        assertEquals(0,KeyboardRules.target(rules,a));
        rules.edit().putBoolean(KeyboardRules.CUSTOM,true).apply();
        assertEquals(KeyEvent.KEYCODE_F5,KeyboardRules.target(rules,a));
        assertEquals(0,KeyboardRules.target(rules,b));
    }

    @Test public void profilesRoundTripIpv6AndGroup() throws Exception {
        JSONObject entry = new JSONObject().put("address","[::1]:3389").put("user","demo")
                .put("group","工作").put("star",true);
        var file = ProfileArchive.encode(new JSONArray().put(entry));
        JSONObject result = ProfileArchive.read(new ByteArrayInputStream(file)).getJSONObject(0);
        assertEquals("工作",result.getString("group"));
        assertTrue(result.getBoolean("star"));
        assertFalse(result.has("password"));
    }

    @Test public void importingAgainSkipsSameWindowsAccountButKeepsDifferentUsersAndPorts() {
        String existing = ProfileArchive.identity("PC.example", "Demo");
        assertEquals(existing, ProfileArchive.identity("pc.example", "demo"));
        assertNotEquals(existing, ProfileArchive.identity("pc.example:3390", "demo"));
        assertNotEquals(existing, ProfileArchive.identity("pc.example", "other"));
    }

    @Test public void rejectEntireInvalidArchiveBeforeSavingAnyRow() throws Exception {
        JSONArray entries = new JSONArray().put(new JSONObject().put("address","rdp.example").put("user","abc"))
                .put(new JSONObject().put("address","user:secret@host").put("user","abc"));
        assertThrows(java.io.IOException.class, () -> ProfileArchive.encode(entries));
        assertThrows(java.io.IOException.class, () -> ProfileArchive.read(new ByteArrayInputStream(new byte[1048577])));
    }

    @Test public void dragSnapsAndDoesNotClick() {
        var context = RuntimeEnvironment.getApplication();
        FrameLayout root = new FrameLayout(context);
        ImageButton button = new ImageButton(context);
        root.addView(button);
        new SessionControlsPosition(root,button,12);
        root.layout(0,0,900,600);
        button.layout(0,0,48,48);
        boolean[] clicked = {false};
        button.setOnClickListener(v -> clicked[0]=true);
        button.dispatchTouchEvent(MotionEvent.obtain(1,1,0,20,20,0));
        button.dispatchTouchEvent(MotionEvent.obtain(1,2,2,-600,120,0));
        button.dispatchTouchEvent(MotionEvent.obtain(1,3,1,-600,120,0));
        assertEquals(12f,button.getX(),0.5f);
        assertFalse(clicked[0]);
    }

    @Test public void latencyIsNotFabricatedWhenProbeFails() {
        assertEquals("未测得",SessionPerformance.quality(-1));
        assertEquals("良好",SessionPerformance.quality(40));
        assertEquals("一般",SessionPerformance.quality(120));
        assertEquals("偏高",SessionPerformance.quality(250));
    }
}
