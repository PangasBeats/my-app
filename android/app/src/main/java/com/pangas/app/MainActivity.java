package com.pangas.app;

import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.os.Bundle;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.widget.Toast;
import com.getcapacitor.BridgeActivity;
import java.io.OutputStream;
import java.util.Set;
import java.util.UUID;

public class MainActivity extends BridgeActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // Give the WebView a native bridge: window.AndroidPrint.printText("...")
        // This runs in REAL Java, not in the browser, so Bluetooth works every time.
        getBridge().getWebView().addJavascriptInterface(new AndroidPrint(this), "AndroidPrint");
    }

    public static class AndroidPrint {
        private final Activity activity;
        private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

        AndroidPrint(Activity a) { activity = a; }

        // Called from HTML: window.AndroidPrint.printText(receiptText)
        @JavascriptInterface
        public void printText(final String text) {
            activity.runOnUiThread(() -> {
                try {
                    BluetoothAdapter bt = BluetoothAdapter.getDefaultAdapter();
                    if (bt == null) { toast("This phone has no Bluetooth"); return; }
                    if (!bt.isEnabled()) { toast("Turn Bluetooth ON first"); return; }
                    // Find paired printer - name contains PRINTER / POS / THERMAL / 58 / 80 / BT
                    BluetoothDevice printer = null;
                    Set<BluetoothDevice> paired = bt.getBondedDevices();
                    for (BluetoothDevice d : paired) {
                        String n = (d.getName() == null ? "" : d.getName().toUpperCase());
                        if (n.contains("PRINT") || n.contains("POS") || n.contains("THERMAL") || n.contains("58") || n.contains("80") || n.contains("BT-") || n.contains("MPT") || n.contains("RPP")) { printer = d; break; }
                    }
                    if (printer == null && paired != null && !paired.isEmpty()) {
                        // No name match - use first paired device (usually the printer if only 1 paired)
                        printer = paired.iterator().next();
                    }
                    if (printer == null) { toast("No paired Bluetooth printer. Pair it in Settings > Bluetooth first."); return; }
                    final BluetoothDevice dev = printer;
                    new Thread(() -> {
                        try {
                            BluetoothSocket sock = dev.createRfcommSocketToServiceRecord(SPP);
                            sock.connect();
                            OutputStream out = sock.getOutputStream();
                            // ESC/POS: init + text + feed + cut
                            out.write(new byte[]{0x1B, 0x40});
                            out.write(text.getBytes("UTF-8"));
                            out.write("\n\n\n".getBytes("UTF-8"));
                            out.write(new byte[]{0x1D, 0x56, 0x00});
                            out.flush();
                            Thread.sleep(500);
                            out.close(); sock.close();
                            activity.runOnUiThread(() -> toast("Printed to " + dev.getName()));
                        } catch (Exception e) {
                            activity.runOnUiThread(() -> toast("Print failed: " + e.getMessage() + ". Make sure printer is ON + paired."));
                        }
                    }).start();
                } catch (Exception e) { toast("Print error: " + e.getMessage()); }
            });
        }

        // Called from HTML: window.AndroidPrint.printHtml("<h2>Report...</h2>")
        // Uses Android's real PrintManager - shows system print dialog, works in APK
        @JavascriptInterface
        public void printHtml(final String html) {
            activity.runOnUiThread(() -> {
                try {
                    WebView wv = new WebView(activity);
                    wv.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null);
                    wv.setWebViewClient(new android.webkit.WebViewClient() {
                        @Override public void onPageFinished(WebView v, String url) {
                            PrintManager pm = (PrintManager) activity.getSystemService(Context.PRINT_SERVICE);
                            PrintDocumentAdapter adapter = v.createPrintDocumentAdapter("SHOP-REPORT");
                            pm.print("SHOP-REPORT", adapter, new PrintAttributes.Builder().build());
                        }
                    });
                } catch (Exception e) { toast("Print error: " + e.getMessage()); }
            });
        }

        private void toast(String s) { Toast.makeText(activity, s, Toast.LENGTH_LONG).show(); }
    }
}
