package com.pangas.app;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.ContentValues;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;
import android.os.Build;
import android.os.Bundle;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.widget.Toast;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import com.getcapacitor.BridgeActivity;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public class MainActivity extends BridgeActivity {
    private static final int REQ_BT = 1001;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getBridge().getWebView().addJavascriptInterface(new AndroidPrint(this), "AndroidPrint");
        // Ask for Bluetooth permission on first open - Android 12+ requires this at RUNTIME
        requestBtPermission();
        // Ask for Camera permission - needed for LIVE barcode scanner
        requestCameraPermission();
    }

    private void requestBtPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            List<String> need = new ArrayList<>();
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED)
                need.add(Manifest.permission.BLUETOOTH_CONNECT);
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED)
                need.add(Manifest.permission.BLUETOOTH_SCAN);
            if (!need.isEmpty()) {
                ActivityCompat.requestPermissions(this, need.toArray(new String[0]), REQ_BT);
            }
        }
    }

    private void requestCameraPermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.CAMERA}, 1002);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code == REQ_BT) {
            boolean ok = true;
            for (int r : results) if (r != PackageManager.PERMISSION_GRANTED) ok = false;
            Toast.makeText(this, ok ? "Bluetooth permission granted - you can print now" : "Bluetooth permission denied - tap Print again and Allow", Toast.LENGTH_LONG).show();
        }
    }

    public static class AndroidPrint {
        private final Activity activity;
        private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
        AndroidPrint(Activity a) { activity = a; }

        @JavascriptInterface
        public void printText(final String text) {
            activity.runOnUiThread(() -> {
                // If permission not yet granted, ask and stop - user taps Print again after Allow
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    if (ContextCompat.checkSelfPermission(activity, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                        ActivityCompat.requestPermissions(activity, new String[]{Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN}, 1001);
                        toast("Tap Allow for Bluetooth, then tap Print again");
                        return;
                    }
                }
                try {
                    BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
                    if (bt == null) { toast("This phone has no Bluetooth"); return; }
                    if (!bt.isEnabled()) { toast("Turn Bluetooth ON first"); return; }
                    BluetoothDevice printer = null;
                    Set<BluetoothDevice> paired = bt.getBondedDevices();
                    for (BluetoothDevice d : paired) {
                        String n = (d.getName() == null ? "" : d.getName().toUpperCase());
                        if (n.contains("PRINT") || n.contains("POS") || n.contains("THERMAL") || n.contains("58") || n.contains("80") || n.contains("BT-") || n.contains("MPT") || n.contains("RPP")) { printer = d; break; }
                    }
                    if (printer == null && paired != null && !paired.isEmpty()) printer = paired.iterator().next();
                    if (printer == null) { toast("No paired Bluetooth printer. Pair it in Settings > Bluetooth first."); return; }
                    final BluetoothDevice dev = printer;
                    new Thread(() -> {
                        try {
                            BluetoothSocket sock = dev.createRfcommSocketToServiceRecord(SPP);
                            sock.connect();
                            OutputStream out = sock.getOutputStream();
                            out.write(new byte[]{0x1B, 0x40});
                            out.write(text.getBytes("UTF-8"));
                            out.write("\n\n\n".getBytes("UTF-8"));
                            out.write(new byte[]{0x1D, 0x56, 0x00});
                            out.flush(); Thread.sleep(500); out.close(); sock.close();
                            activity.runOnUiThread(() -> toast("Printed to " + dev.getName()));
                        } catch (Exception e) {
                            activity.runOnUiThread(() -> toast("Print failed: " + e.getMessage()));
                        }
                    }).start();
                } catch (Exception e) { toast("Print error: " + e.getMessage()); }
            });
        }

        // EXPORTS / BACKUP: Called from HTML downloadCSV() / doBackup()
        // Writes file to Downloads/PANGAS/ via MediaStore - works in APK, no permission needed on Android 10+
        @JavascriptInterface
        public void saveFile(final String filename, final String content) {
            activity.runOnUiThread(() -> {
                try {
                    ContentValues values = new ContentValues();
                    values.put(MediaStore.MediaColumns.DISPLAY_NAME, filename);
                    values.put(MediaStore.MediaColumns.MIME_TYPE, filename.endsWith(".json") ? "application/json" : "text/csv");
                    values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/PANGAS");
                    Uri uri = activity.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                    if (uri == null) { toast("Could not save file"); return; }
                    OutputStream out = activity.getContentResolver().openOutputStream(uri);
                    out.write(content.getBytes("UTF-8"));
                    out.close();
                    toast("Saved: Downloads / PANGAS / " + filename);
                } catch (Exception e) { toast("Save failed: " + e.getMessage()); }
            });
        }

        // SHARE: WhatsApp / Gmail / Drive share sheet for Daily Report + Debt Reminders
        @JavascriptInterface
        public void shareText(final String subject, final String text) {
            activity.runOnUiThread(() -> {
                try {
                    android.content.Intent send = new android.content.Intent(android.content.Intent.ACTION_SEND);
                    send.setType("text/plain");
                    send.putExtra(android.content.Intent.EXTRA_SUBJECT, subject);
                    send.putExtra(android.content.Intent.EXTRA_TEXT, text);
                    activity.startActivity(android.content.Intent.createChooser(send, "Share via..."));
                } catch (Exception e) { toast("Share failed: " + e.getMessage()); }
            });
        }

        @JavascriptInterface
        public void printHtml(final String html) {
            activity.runOnUiThread(() -> {
                try {
                    WebView wv = new WebView(activity);
                    wv.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null);
                    wv.setWebViewClient(new android.webkit.WebViewClient() {
                        @Override public void onPageFinished(WebView v, String url) {
                            PrintManager pm = (PrintManager) activity.getSystemService(Context.PRINT_SERVICE);
                            pm.print("SHOP-REPORT", v.createPrintDocumentAdapter("SHOP-REPORT"), new PrintAttributes.Builder().build());
                        }
                    });
                } catch (Exception e) { toast("Print error: " + e.getMessage()); }
            });
        }
        private void toast(String s) { Toast.makeText(activity, s, Toast.LENGTH_LONG).show(); }
    }
}
