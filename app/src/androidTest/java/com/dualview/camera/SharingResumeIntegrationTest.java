package com.dualview.camera;

import android.content.*;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class SharingResumeIntegrationTest {
    interface Check { boolean ok(); }
    private void await(Check check) throws Exception {
        long end = System.currentTimeMillis() + 10000;
        while (System.currentTimeMillis() < end) { if (check.ok()) return; Thread.sleep(100); }
        fail("Timed out waiting for sharing lifecycle");
    }
    @Test public void enabledSharingResumesButExplicitStopsStayStopped() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        boolean original = CameraSharingService.sharingWanted(context);
        context.stopService(new Intent(context, CameraSharingService.class)); await(() -> !CameraSharingService.running);
        CameraSharingService.setSharingWanted(context, true);
        try (ActivityScenario<ScreenOffActivity> screen = ActivityScenario.launch(ScreenOffActivity.class)) {
            // No autostart intent: an existing/restored screen must use the remembered state.
            await(() -> CameraSharingService.running);
            screen.moveToState(Lifecycle.State.CREATED);
            context.stopService(new Intent(context, CameraSharingService.class)); await(() -> !CameraSharingService.running);
            screen.moveToState(Lifecycle.State.RESUMED); await(() -> CameraSharingService.running);
            screen.recreate(); await(() -> CameraSharingService.running);
            click(screen, "Stop sharing");
            await(() -> !CameraSharingService.running); assertFalse(CameraSharingService.sharingWanted(context));
            screen.moveToState(Lifecycle.State.CREATED); screen.moveToState(Lifecycle.State.RESUMED);
            Thread.sleep(500); assertFalse("Explicit Stop must survive returning to the screen", CameraSharingService.running);
            click(screen, "Start sharing");
            await(() -> CameraSharingService.running);
            context.startService(new Intent(context, CameraSharingService.class).setAction(CameraSharingService.STOP));
            await(() -> !CameraSharingService.running); assertFalse(CameraSharingService.sharingWanted(context));
            screen.recreate(); Thread.sleep(500); assertFalse("Notification Stop must survive screen restoration", CameraSharingService.running);
        } finally {
            context.stopService(new Intent(context, CameraSharingService.class));
            CameraSharingService.setSharingWanted(context, original);
        }
    }
    private void click(ActivityScenario<ScreenOffActivity> screen, String label) throws Exception {
        AtomicBoolean clicked = new AtomicBoolean();
        await(() -> {
            screen.onActivity(activity -> {
                Button found = button(activity.findViewById(android.R.id.content), label);
                if (found != null) { found.performClick(); clicked.set(true); }
            }); return clicked.get();
        });
    }
    private Button button(View view, String label) {
        if (view instanceof Button && ((Button) view).getText().toString().equals(label)) return (Button) view;
        if (view instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) {
            Button found = button(((ViewGroup) view).getChildAt(i), label); if (found != null) return found;
        }
        return null;
    }
}
