/*
 * Radiowecker
 * Copyright (C) 2026 The Radiowecker contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package de.jbio.radiowecker.webhooks;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.volley.DefaultRetryPolicy;
import com.android.volley.Request;
import com.android.volley.RequestQueue;
import com.android.volley.VolleyError;
import com.android.volley.toolbox.StringRequest;
import com.android.volley.toolbox.Volley;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Sends {@link WebhookRequest}s with Volley: short timeout, one retry, no caching and a
 * limit on concurrently pending requests so that nothing piles up.
 */
public final class WebhookClient {

    public interface ResultListener {
        /** Called on the main thread. */
        void onResult(boolean success);
    }

    private static final String TAG = WebhookClient.class.getSimpleName();
    private static final int TIMEOUT_MILLIS = 5000;
    private static final int MAX_RETRIES = 1;
    private static final int MAX_PENDING_REQUESTS = 10;

    private static WebhookClient instance;

    private final Context appContext;
    private final AtomicInteger pendingRequests = new AtomicInteger();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private RequestQueue requestQueue;

    private WebhookClient(Context context) {
        appContext = context.getApplicationContext();
    }

    @NonNull
    public static synchronized WebhookClient getInstance(@NonNull Context context) {
        if (instance == null) {
            instance = new WebhookClient(context);
        }
        return instance;
    }

    private synchronized RequestQueue getRequestQueue() {
        if (requestQueue == null) {
            requestQueue = Volley.newRequestQueue(appContext);
        }
        return requestQueue;
    }

    /**
     * Enqueues the request. Never throws; failures are logged and reported to the listener.
     */
    public void send(@NonNull WebhookRequest request, @Nullable ResultListener listener) {
        if (pendingRequests.incrementAndGet() > MAX_PENDING_REQUESTS) {
            pendingRequests.decrementAndGet();
            Log.w(TAG, "Too many pending webhook requests, dropping " + request.method);
            postResult(listener, false);
            return;
        }
        try {
            getRequestQueue().add(buildRequest(request, listener));
        } catch (RuntimeException e) {
            pendingRequests.decrementAndGet();
            Log.e(TAG, "Failed to enqueue webhook request", e);
            postResult(listener, false);
        }
    }

    private Request<String> buildRequest(WebhookRequest request, ResultListener listener) {
        int method = (request.method == WebhookConfig.Method.GET)
                ? Request.Method.GET : Request.Method.POST;
        StringRequest volleyRequest = new StringRequest(
                method, request.url,
                response -> onFinished(listener, true, null),
                error -> onFinished(listener, false, error)
        ) {
            @Override
            public String getBodyContentType() {
                return WebhookRequest.CONTENT_TYPE_JSON;
            }

            @Override
            public byte[] getBody() {
                if (request.body == null) return null;
                return request.body.getBytes(StandardCharsets.UTF_8);
            }
        };
        volleyRequest.setShouldCache(false);
        volleyRequest.setRetryPolicy(new DefaultRetryPolicy(
                TIMEOUT_MILLIS, MAX_RETRIES, DefaultRetryPolicy.DEFAULT_BACKOFF_MULT
        ));
        return volleyRequest;
    }

    private void onFinished(ResultListener listener, boolean success, VolleyError error) {
        pendingRequests.decrementAndGet();
        if (!success) {
            int status = (error != null && error.networkResponse != null)
                    ? error.networkResponse.statusCode : -1;
            Log.w(TAG, "Webhook request failed, status " + status, error);
        }
        report(listener, success);
    }

    private void postResult(ResultListener listener, boolean success) {
        if (listener == null) return;
        mainHandler.post(() -> report(listener, success));
    }

    private static void report(ResultListener listener, boolean success) {
        if (listener == null) return;
        try {
            listener.onResult(success);
        } catch (RuntimeException e) {
            Log.e(TAG, "Webhook result listener failed", e);
        }
    }
}
