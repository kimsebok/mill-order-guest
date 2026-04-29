package com.example.orderguest;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.provider.Settings;
import android.view.WindowManager;
import android.widget.Button;

public class WifiManager {
    private final Context context;
    private final ConnectivityManager connectivityManager;
    private Dialog noWifiDialog;
    private ConnectivityManager.NetworkCallback networkCallback;
    private OnWifiStateChangeListener wifiStateChangeListener;

    public interface OnWifiStateChangeListener {
        void onWifiConnected();
        void onWifiDisconnected();
    }

    public WifiManager(Context context) {
        this.context = context;
        this.connectivityManager = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        setupNetworkCallback();
    }

    public void setOnWifiStateChangeListener(OnWifiStateChangeListener listener) {
        this.wifiStateChangeListener = listener;
    }

    private void setupNetworkCallback() {
        networkCallback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(Network network) {
                super.onAvailable(network);
                if (context instanceof Activity) {
                    ((Activity) context).runOnUiThread(() -> {
                        hideNoWifiDialog();
                        if (wifiStateChangeListener != null) {
                            wifiStateChangeListener.onWifiConnected();
                        }
                    });
                }
            }

            @Override
            public void onLost(Network network) {
                super.onLost(network);
                if (context instanceof Activity) {
                    ((Activity) context).runOnUiThread(() -> {
                        showNoWifiDialog();
                        if (wifiStateChangeListener != null) {
                            wifiStateChangeListener.onWifiDisconnected();
                        }
                    });
                }
            }
        };

        NetworkRequest request = new NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .build();
        connectivityManager.registerNetworkCallback(request, networkCallback);
    }

    public boolean isWifiConnected() {
        NetworkCapabilities capabilities = connectivityManager
                .getNetworkCapabilities(connectivityManager.getActiveNetwork());
        return capabilities != null &&
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
    }

    public void checkWifiState() {
        if (!isWifiConnected()) {
            showNoWifiDialog();
        } else {
            hideNoWifiDialog();
        }
    }

    private void showNoWifiDialog() {
        if (noWifiDialog == null) {
            noWifiDialog = new Dialog(context);
            noWifiDialog.setContentView(R.layout.dialog_no_wifi);
            noWifiDialog.setCancelable(false);
            noWifiDialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            noWifiDialog.getWindow().setLayout(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT
            );
        }

        if (!noWifiDialog.isShowing()) {
            noWifiDialog.show();
        }
    }

    private void hideNoWifiDialog() {
        if (noWifiDialog != null && noWifiDialog.isShowing()) {
            noWifiDialog.dismiss();
        }
    }

    public void cleanup() {
        if (connectivityManager != null && networkCallback != null) {
            connectivityManager.unregisterNetworkCallback(networkCallback);
        }
        if (noWifiDialog != null) {
            noWifiDialog.dismiss();
            noWifiDialog = null;
        }
    }
}
