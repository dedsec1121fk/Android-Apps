package com.dedsec.terminal;

import android.app.PendingIntent;
import android.appwidget.*;
import android.content.*;
import android.widget.RemoteViews;

/** A clock and an explicit launch action. No timers or external command intents. */
public final class TerminalWidget extends AppWidgetProvider {
    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        String pkg = context.getPackageName();
        int layout = context.getResources().getIdentifier("dedsec_terminal_card","layout",pkg);
        int target = context.getResources().getIdentifier("terminal_launch","id",pkg);
        RemoteViews card = new RemoteViews(pkg, layout);
        Intent open = pkg.equals("com.dedsec.applauncher")
            ? new Intent().setClassName(pkg,pkg+".HomeActivity").putExtra("fk_open_embedded","com.dedsec.terminal")
            : new Intent(context, TerminalActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        card.setOnClickPendingIntent(target, PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE));
        manager.updateAppWidget(ids, card);
    }
}
