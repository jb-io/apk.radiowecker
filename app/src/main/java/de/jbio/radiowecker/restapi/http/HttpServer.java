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

package de.jbio.radiowecker.restapi.http;

import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Small blocking HTTP/1.1 server: one accept thread plus a bounded worker pool.
 * Every connection serves exactly one request and is closed afterwards.
 * <p>
 * Defensive by design: socket read timeout, request size limits, bounded queue (503 when
 * exhausted) and every exception is turned into an error response instead of escaping.
 */
public final class HttpServer {

    private static final String TAG = HttpServer.class.getSimpleName();
    public static final int DEFAULT_THREADS = 4;
    public static final int DEFAULT_QUEUE_SIZE = 8;
    public static final int DEFAULT_SOCKET_TIMEOUT_MILLIS = 10_000;
    /** Maximum time to receive a complete request, regardless of the read timeout. */
    public static final int DEFAULT_REQUEST_TIMEOUT_MILLIS = 30_000;
    private static final int BACKLOG = 16;
    private static final long ACCEPT_ERROR_DELAY_MILLIS = 200;
    private static final int DRAIN_TIMEOUT_MILLIS = 500;

    /**
     * Decides which clients may talk to the server. This is not authentication.
     */
    public interface AccessPolicy {
        boolean isClientAllowed(@NonNull InetAddress address);

        /**
         * @param host the value of the Host header (may contain a port), null if missing.
         */
        boolean isHostAllowed(@Nullable String host);
    }

    private final int port;
    private final HttpHandler handler;
    private final AccessPolicy accessPolicy;
    private final HttpRequestParser parser = new HttpRequestParser();
    private final int socketTimeoutMillis;
    private final int requestTimeoutMillis;
    private final ThreadPoolExecutor executor;
    /** Accepted connections (queued or in progress), closed by {@link #stop()}. */
    private final Set<Socket> connections = ConcurrentHashMap.newKeySet();
    private ServerSocket serverSocket;
    private Thread acceptThread;

    public HttpServer(int port, @NonNull HttpHandler handler,
                      @NonNull AccessPolicy accessPolicy) {
        this(port, handler, accessPolicy, DEFAULT_THREADS, DEFAULT_QUEUE_SIZE,
                DEFAULT_SOCKET_TIMEOUT_MILLIS);
    }

    public HttpServer(int port, @NonNull HttpHandler handler,
                      @NonNull AccessPolicy accessPolicy, int threads, int queueSize,
                      int socketTimeoutMillis) {
        this(port, handler, accessPolicy, threads, queueSize, socketTimeoutMillis,
                DEFAULT_REQUEST_TIMEOUT_MILLIS);
    }

    public HttpServer(int port, @NonNull HttpHandler handler,
                      @NonNull AccessPolicy accessPolicy, int threads, int queueSize,
                      int socketTimeoutMillis, int requestTimeoutMillis) {
        this.port = port;
        this.handler = handler;
        this.accessPolicy = accessPolicy;
        this.socketTimeoutMillis = socketTimeoutMillis;
        this.requestTimeoutMillis = requestTimeoutMillis;
        AtomicInteger counter = new AtomicInteger();
        executor = new ThreadPoolExecutor(
                threads, threads, 30, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(queueSize),
                runnable -> {
                    String name = "HttpWorker-" + counter.incrementAndGet();
                    Thread thread = new Thread(runnable, name);
                    thread.setDaemon(true);
                    return thread;
                },
                new ThreadPoolExecutor.AbortPolicy()
        );
        // do not keep idle threads alive all night
        executor.allowCoreThreadTimeOut(true);
    }

    /**
     * Binds the port (all interfaces) and starts accepting connections.
     *
     * @throws IOException if the port cannot be bound, e.g. because it is in use.
     */
    public synchronized void start() throws IOException {
        if (serverSocket != null) return;
        if (executor.isShutdown()) {
            throw new IllegalStateException("A stopped server cannot be restarted");
        }
        ServerSocket socket = new ServerSocket();
        try {
            socket.setReuseAddress(true);
            socket.bind(new InetSocketAddress(port), BACKLOG);
        } catch (IOException e) {
            socket.close();
            throw e;
        }
        serverSocket = socket;
        acceptThread = new Thread(() -> acceptLoop(socket), "HttpServer-" + port);
        acceptThread.setDaemon(true);
        acceptThread.start();
    }

    public synchronized void stop() {
        if (serverSocket != null) {
            try {
                serverSocket.close();
            } catch (IOException e) {
                Log.w(TAG, "Failed to close server socket", e);
            }
            serverSocket = null;
        }
        if (acceptThread != null) {
            acceptThread.interrupt();
            acceptThread = null;
        }
        executor.shutdownNow();
        // Unblocks workers waiting for data and releases queued connections, which
        // shutdownNow() drops without running them.
        for (Socket connection : connections) {
            closeQuietly(connection);
        }
        connections.clear();
    }

    private static void closeQuietly(Socket socket) {
        try {
            socket.close();
        } catch (IOException e) {
            Log.d(TAG, "Failed to close connection", e);
        }
    }

    public synchronized boolean isRunning() {
        return serverSocket != null && !serverSocket.isClosed();
    }

    /**
     * @return the bound port (useful if constructed with port 0), -1 if not running.
     */
    public synchronized int getLocalPort() {
        return (serverSocket != null) ? serverSocket.getLocalPort() : -1;
    }

    private void acceptLoop(ServerSocket socket) {
        while (!socket.isClosed()) {
            Socket client;
            try {
                client = socket.accept();
            } catch (IOException e) {
                if (socket.isClosed()) break;
                Log.w(TAG, "accept() failed", e);
                if (!sleep(ACCEPT_ERROR_DELAY_MILLIS)) break;
                continue;
            }
            dispatch(client);
        }
        Log.d(TAG, "Accept loop finished");
    }

    private void dispatch(Socket client) {
        connections.add(client);
        try {
            executor.execute(() -> handleConnection(client));
        } catch (RejectedExecutionException e) {
            Log.w(TAG, "Server busy, rejecting connection");
            connections.remove(client);
            reject(client);
        }
    }

    private void reject(Socket client) {
        try (Socket socket = client) {
            socket.setSoTimeout(socketTimeoutMillis);
            HttpResponseWriter.write(
                    HttpResponse.error(HttpStatus.SERVICE_UNAVAILABLE, "Server busy"),
                    socket.getOutputStream()
            );
        } catch (IOException e) {
            Log.d(TAG, "Failed to reject connection", e);
        }
    }

    private void handleConnection(Socket client) {
        try (Socket socket = client) {
            socket.setSoTimeout(socketTimeoutMillis);
            DeadlineInputStream deadlineIn = new DeadlineInputStream(
                    socket, socketTimeoutMillis, DeadlineInputStream.now() + requestTimeoutMillis
            );
            InputStream in = new BufferedInputStream(deadlineIn);
            OutputStream out = new BufferedOutputStream(socket.getOutputStream());
            HttpResponse response;
            try {
                response = process(socket.getInetAddress(), in, out);
            } catch (SocketTimeoutException e) {
                response = HttpResponse.error(HttpStatus.REQUEST_TIMEOUT, "Request timeout");
            }
            if (response != null) {
                HttpResponseWriter.write(response, out);
                socket.shutdownOutput();
                deadlineIn.setDeadline(DeadlineInputStream.now() + DRAIN_TIMEOUT_MILLIS);
                drainQuietly(in);
            }
        } catch (IOException e) {
            Log.d(TAG, "Connection failed", e);
        } catch (RuntimeException e) {
            Log.e(TAG, "Unexpected error while handling a connection", e);
        } finally {
            connections.remove(client);
        }
    }

    @Nullable
    HttpResponse process(@NonNull InetAddress clientAddress, @NonNull InputStream in,
                         @NonNull OutputStream out) throws IOException {
        if (!accessPolicy.isClientAllowed(clientAddress)) {
            return HttpResponse.error(HttpStatus.FORBIDDEN, "Client not allowed");
        }
        HttpRequest request;
        try {
            request = parser.parse(in, () -> HttpResponseWriter.writeContinue(out));
        } catch (HttpException e) {
            return e.toResponse();
        }
        if (request == null) return null;
        if (!accessPolicy.isHostAllowed(request.getHeader("host"))) {
            return HttpResponse.error(HttpStatus.FORBIDDEN, "Host not allowed");
        }
        try {
            return handler.handle(request);
        } catch (HttpException e) {
            return e.toResponse();
        } catch (RuntimeException e) {
            Log.e(TAG, "Request handler failed for " + request, e);
            return HttpResponse.error(HttpStatus.INTERNAL_SERVER_ERROR, "Internal server error");
        }
    }

    /**
     * Reads (a bounded amount of) unread request data before closing. Closing a socket with
     * unread data makes the client receive a reset instead of the response.
     */
    private static void drainQuietly(InputStream in) {
        try {
            byte[] buffer = new byte[1024];
            int total = 0;
            int read;
            while (total < HttpRequestParser.DEFAULT_MAX_REQUEST_BYTES
                    && (read = in.read(buffer)) >= 0) {
                total += read;
            }
        } catch (IOException e) {
            Log.d(TAG, "Client did not close the connection in time", e);
        }
    }

    private static boolean sleep(long millis) {
        try {
            Thread.sleep(millis);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
