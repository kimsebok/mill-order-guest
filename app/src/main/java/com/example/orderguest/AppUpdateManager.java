package com.example.orderguest;

import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.Settings;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.NonNull;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class AppUpdateManager {
    private static final String TAG = "AppUpdateManager";
    private static final String LATEST_RELEASE_API =
            "https://api.github.com/repos/kimsebok/mill-order-guest/releases/latest";

    private final MainActivity activity;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final DownloadManager downloadManager;
    private BroadcastReceiver downloadReceiver;
    private long downloadingId = -1L;

    public AppUpdateManager(@NonNull MainActivity activity) {
        this.activity = activity;
        this.downloadManager = (DownloadManager) activity.getSystemService(Context.DOWNLOAD_SERVICE);
    }

    public void checkForUpdatesOnLaunch() {
        executor.execute(() -> {
            try {
                ReleaseInfo latest = fetchLatestRelease();
                if (latest == null) return;

                long currentVersionCode = getCurrentVersionCode();
                if (latest.versionCode > currentVersionCode) {
                    activity.runOnUiThread(() -> showUpdateDialog(latest));
                }
            } catch (Exception e) {
                Log.e(TAG, "업데이트 확인 실패", e);
            }
        });
    }

    public void cleanup() {
        if (downloadReceiver != null) {
            try {
                activity.unregisterReceiver(downloadReceiver);
            } catch (IllegalArgumentException ignored) {
                // 이미 해제된 경우 무시
            }
            downloadReceiver = null;
        }
        executor.shutdownNow();
    }

    private ReleaseInfo fetchLatestRelease() throws Exception {
        HttpURLConnection connection = null;
        BufferedReader reader = null;
        try {
            URL url = new URL(LATEST_RELEASE_API);
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("GET");
            connection.setRequestProperty("Accept", "application/vnd.github+json");
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);

            int code = connection.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) {
                Log.w(TAG, "릴리즈 조회 실패 code=" + code);
                return null;
            }

            reader = new BufferedReader(new InputStreamReader(connection.getInputStream()));
            StringBuilder json = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                json.append(line);
            }

            JSONObject obj = new JSONObject(json.toString());
            String tag = obj.optString("tag_name", "");
            JSONArray assets = obj.optJSONArray("assets");
            if (assets == null) return null;

            String apkUrl = null;
            for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.optJSONObject(i);
                if (asset == null) continue;
                String name = asset.optString("name", "");
                if (name.endsWith(".apk")) {
                    apkUrl = asset.optString("browser_download_url", null);
                    break;
                }
            }

            if (apkUrl == null || tag.isEmpty()) return null;

            long remoteCode = parseVersionCode(tag);
            if (remoteCode <= 0) return null;
            return new ReleaseInfo(tag, remoteCode, apkUrl);
        } finally {
            if (reader != null) reader.close();
            if (connection != null) connection.disconnect();
        }
    }

    private long getCurrentVersionCode() throws Exception {
        PackageInfo info = activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return info.getLongVersionCode();
        }
        return info.versionCode;
    }

    private long parseVersionCode(String tag) {
        // ex) v1.2.3 -> 10203
        String normalized = tag.trim().toLowerCase();
        if (normalized.startsWith("v")) normalized = normalized.substring(1);
        String[] parts = normalized.split("\\.");
        if (parts.length < 3) return -1;

        try {
            int major = Integer.parseInt(parts[0]);
            int minor = Integer.parseInt(parts[1]);
            int patch = Integer.parseInt(parts[2]);
            return major * 10000L + minor * 100L + patch;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private void showUpdateDialog(ReleaseInfo info) {
        new AlertDialog.Builder(activity)
                .setTitle("업데이트 안내")
                .setMessage("새 버전(" + info.tag + ")이 있습니다.\n지금 업데이트하시겠습니까?")
                .setCancelable(false)
                .setPositiveButton("업데이트", (dialog, which) -> startDownload(info))
                .setNegativeButton("나중에", null)
                .show();
    }

    private void startDownload(ReleaseInfo info) {
        if (downloadManager == null) {
            Toast.makeText(activity, "다운로드 서비스를 사용할 수 없습니다.", Toast.LENGTH_SHORT).show();
            return;
        }

        registerDownloadReceiver();
        String fileName = "orderguest-" + info.tag + ".apk";
        DownloadManager.Request request = new DownloadManager.Request(Uri.parse(info.apkUrl))
                .setTitle("OrderGuest 업데이트")
                .setDescription(info.tag + " 다운로드 중")
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(true)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(activity, Environment.DIRECTORY_DOWNLOADS, fileName);

        downloadingId = downloadManager.enqueue(request);
        Toast.makeText(activity, "업데이트 다운로드를 시작합니다.", Toast.LENGTH_SHORT).show();
    }

    private void registerDownloadReceiver() {
        if (downloadReceiver != null) return;

        downloadReceiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                long completedId = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1);
                if (completedId != downloadingId) return;

                Uri apkUri = downloadManager.getUriForDownloadedFile(completedId);
                if (apkUri == null) {
                    Toast.makeText(activity, "APK 파일을 찾을 수 없습니다.", Toast.LENGTH_SHORT).show();
                    return;
                }

                promptInstall(apkUri);
            }
        };

        IntentFilter filter = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            activity.registerReceiver(downloadReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            activity.registerReceiver(downloadReceiver, filter);
        }
    }

    private void promptInstall(Uri apkUri) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                && !activity.getPackageManager().canRequestPackageInstalls()) {
            Toast.makeText(activity, "이 앱의 설치 권한을 허용한 뒤 다시 시도해주세요.", Toast.LENGTH_LONG).show();
            Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + activity.getPackageName()));
            activity.startActivity(intent);
            return;
        }

        Intent installIntent = new Intent(Intent.ACTION_VIEW);
        installIntent.setDataAndType(apkUri, "application/vnd.android.package-archive");
        installIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            activity.startActivity(installIntent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(activity, "설치 앱을 찾을 수 없습니다.", Toast.LENGTH_SHORT).show();
        }
    }

    private static class ReleaseInfo {
        final String tag;
        final long versionCode;
        final String apkUrl;

        ReleaseInfo(String tag, long versionCode, String apkUrl) {
            this.tag = tag;
            this.versionCode = versionCode;
            this.apkUrl = apkUrl;
        }
    }
}
