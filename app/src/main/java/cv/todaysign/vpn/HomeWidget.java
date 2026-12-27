package cv.todaysign.vpn;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/**
 * Home-screen widget (v1.8): shows connection status / mode / exit
 * location+IP, big tap-to-connect/disconnect button (last used mode, same
 * logic as the Quick Settings tile). Tapping the body opens the app.
 */
public class HomeWidget extends AppWidgetProvider {
    public static final String ACTION_TOGGLE = "cv.todaysign.vpn.WIDGET_TOGGLE";

    /** Refresh all widget instances (called on connection changes). */
    public static void requestUpdate(Context ctx) {
        try {
            AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
            int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, HomeWidget.class));
            if (ids.length == 0) return;
            Intent intent = new Intent(ctx, HomeWidget.class);
            intent.setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE);
            intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids);
            ctx.sendBroadcast(intent);
        } catch (Exception ignored) {}
    }

    @Override public void onUpdate(Context ctx, AppWidgetManager mgr, int[] ids) {
        for (int id : ids) mgr.updateAppWidget(id, buildViews(ctx));
    }

    @Override public void onReceive(Context ctx, Intent intent) {
        super.onReceive(ctx, intent);
        if (intent == null || !ACTION_TOGGLE.equals(intent.getAction())) return;
        ConnToggle.Result r = ConnToggle.toggle(ctx);
        AppLog.add("Home widget: " + r.kind
                + (r.mode == null ? "" : " " + ConnState.label(r.mode)));
        if (ConnToggle.NEED_PERMISSION.equals(r.kind)
                || ConnToggle.NOT_CONFIGURED.equals(r.kind)) {
            Intent open = new Intent(ctx, MainActivity.class);
            if (ConnToggle.NEED_PERMISSION.equals(r.kind)) {
                open.putExtra("qs_connect", true);
                open.putExtra("qs_mode", r.mode);
            }
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(open);
        }
        requestUpdate(ctx);
    }

    private RemoteViews buildViews(Context ctx) {
        RemoteViews views = new RemoteViews(ctx.getPackageName(), R.layout.widget_home);
        String running = ConnToggle.runningMode();
        String connecting = ConnToggle.connectingMode();
        String status, button;
        if (running != null) {
            status = ConnState.DNS_PROXY.equals(running) ? "Proxy running" : "Protected";
            button = "Disconnect";
        } else if (connecting != null) {
            status = "Connecting…";
            button = "Cancel";
        } else {
            status = "Not connected";
            button = "Connect";
        }
        views.setTextViewText(R.id.widget_status, status);
        views.setTextViewText(R.id.widget_subtitle, ConnToggle.statusSubtitle(ctx));
        views.setTextViewText(R.id.widget_button, button);

        Intent open = new Intent(ctx, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        views.setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(
                ctx, 11, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));

        Intent toggle = new Intent(ctx, HomeWidget.class);
        toggle.setAction(ACTION_TOGGLE);
        views.setOnClickPendingIntent(R.id.widget_button, PendingIntent.getBroadcast(
                ctx, 12, toggle,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        return views;
    }
}
