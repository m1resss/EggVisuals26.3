package egg.client.util;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Offscreen Win32 application/browser capture & background input injector using Java 25 FFM API.
 * Supports multi-window VR workspaces, window cycling (Chrome/Edge/Yandex/Discord/Telegram/Spotify),
 * per-edge Ambilight color extraction, and non-focus-stealing PostMessageW controls.
 */
public final class ChromeWindowCapture {
    public static final int TEX_W = 960;
    public static final int TEX_H = 540;

    private static final int PW_RENDERFULLCONTENT = 2;
    private static final int BI_RGB = 0;
    private static final int DIB_RGB_COLORS = 0;
    private static final int SRCCOPY = 0x00CC0020;
    private static final int SW_SHOWNOACTIVATE = 4;

    private static final int WM_ACTIVATE = 0x0006;
    private static final int WM_SETFOCUS = 0x0007;
    private static final int WM_KEYDOWN = 0x0100;
    private static final int WM_KEYUP = 0x0101;
    private static final int WM_CHAR = 0x0102;
    private static final int WM_MOUSEMOVE = 0x0200;
    private static final int WM_LBUTTONDOWN = 0x0201;
    private static final int WM_LBUTTONUP = 0x0202;
    private static final int WM_RBUTTONDOWN = 0x0204;
    private static final int WM_RBUTTONUP = 0x0205;
    private static final int WM_MOUSEWHEEL = 0x020A;
    private static final int WM_APPCOMMAND = 0x0319;
    private static final int VK_F5 = 0x74;

    private static final boolean NATIVE_OK;
    private static MethodHandle enumWindows;
    private static MethodHandle isWindowVisible;
    private static MethodHandle isIconic;
    private static MethodHandle isZoomed;
    private static MethodHandle isWindow;
    private static MethodHandle showWindow;
    private static MethodHandle getWindowTextW;
    private static MethodHandle getClassNameW;
    private static MethodHandle getWindowRect;
    private static MethodHandle getWindowThreadProcessId;
    private static MethodHandle screenToClient;
    private static MethodHandle postMessageW;
    private static MethodHandle getDC;
    private static MethodHandle releaseDC;
    private static MethodHandle createCompatibleDC;
    private static MethodHandle deleteDC;
    private static MethodHandle createDIBSection;
    private static MethodHandle selectObject;
    private static MethodHandle deleteObject;
    private static MethodHandle printWindow;
    private static MethodHandle bitBlt;

    static {
        boolean ok = false;
        try {
            Linker linker = Linker.nativeLinker();
            SymbolLookup user32 = SymbolLookup.libraryLookup("user32", Arena.global());
            SymbolLookup gdi32 = SymbolLookup.libraryLookup("gdi32", Arena.global());

            enumWindows = linker.downcallHandle(
                    user32.find("EnumWindows").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG));
            isWindowVisible = linker.downcallHandle(
                    user32.find("IsWindowVisible").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
            isIconic = linker.downcallHandle(
                    user32.find("IsIconic").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
            isZoomed = linker.downcallHandle(
                    user32.find("IsZoomed").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
            isWindow = linker.downcallHandle(
                    user32.find("IsWindow").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
            showWindow = linker.downcallHandle(
                    user32.find("ShowWindow").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
            getWindowTextW = linker.downcallHandle(
                    user32.find("GetWindowTextW").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
            getClassNameW = linker.downcallHandle(
                    user32.find("GetClassNameW").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
            getWindowRect = linker.downcallHandle(
                    user32.find("GetWindowRect").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
            getWindowThreadProcessId = linker.downcallHandle(
                    user32.find("GetWindowThreadProcessId").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
            screenToClient = linker.downcallHandle(
                    user32.find("ScreenToClient").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
            postMessageW = linker.downcallHandle(
                    user32.find("PostMessageW").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG));
            getDC = linker.downcallHandle(
                    user32.find("GetDC").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));
            releaseDC = linker.downcallHandle(
                    user32.find("ReleaseDC").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
            printWindow = linker.downcallHandle(
                    user32.find("PrintWindow").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));

            createCompatibleDC = linker.downcallHandle(
                    gdi32.find("CreateCompatibleDC").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));
            deleteDC = linker.downcallHandle(
                    gdi32.find("DeleteDC").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
            createDIBSection = linker.downcallHandle(
                    gdi32.find("CreateDIBSection").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT,
                            ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
            selectObject = linker.downcallHandle(
                    gdi32.find("SelectObject").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
            deleteObject = linker.downcallHandle(
                    gdi32.find("DeleteObject").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
            bitBlt = linker.downcallHandle(
                    gdi32.find("BitBlt").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT,
                            ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT));
            ok = true;
        } catch (Throwable ignored) {
            ok = false;
        }
        NATIVE_OK = ok;
    }

    private final boolean preferCompanion;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean hasNewFrame = new AtomicBoolean(false);
    private final AtomicBoolean chromeFound = new AtomicBoolean(false);
    private final AtomicReference<int[]> frontPixels = new AtomicReference<>(new int[TEX_W * TEX_H]);
    private volatile int[] ambilightColors = new int[]{0xFF1A2236, 0xFF1A2236, 0xFF1A2236, 0xFF1A2236};
    private volatile int targetFps = 25;
    private volatile long preferredPid = -1L;
    private volatile long lockedHwnd = 0L;
    private volatile long excludeHwnd = 0L;

    private volatile long activeHwnd = 0L;
    private volatile String activeTitle = "";
    private volatile int winLeft = 0;
    private volatile int winTop = 0;
    private volatile int cropInsetX = 0;
    private volatile int cropW = 1280;
    private volatile int cropH = 720;

    private Thread worker;

    public ChromeWindowCapture() {
        this(false);
    }

    public ChromeWindowCapture(boolean preferCompanion) {
        this.preferCompanion = preferCompanion;
    }

    public void setTargetFps(int fps) {
        this.targetFps = Math.max(5, Math.min(30, fps));
    }

    public void setPreferredPid(long pid) {
        this.preferredPid = pid;
        if (pid > 0L) {
            this.lockedHwnd = 0L;
        }
    }

    public long getPreferredPid() {
        return preferredPid;
    }

    public long getActiveHwnd() {
        return activeHwnd;
    }

    public String getActiveTitle() {
        return activeTitle;
    }

    public void setExcludeHwnd(long hwnd) {
        this.excludeHwnd = hwnd;
    }

    public boolean isChromeFound() {
        return chromeFound.get();
    }

    /**
     * Returns [leftRgb, rightRgb, topRgb, bottomRgb] sampled from the captured frame edges.
     */
    public int[] getAmbilightColors() {
        return ambilightColors;
    }

    public void cycleWindow(long otherHwnd) {
        if (!NATIVE_OK) return;
        try (Arena arena = Arena.ofConfined()) {
            List<WindowCandidate> list = collectCandidates(arena, preferredPid, preferCompanion, true);
            if (list.isEmpty()) {
                lockedHwnd = 0L;
                return;
            }
            List<WindowCandidate> filtered = new ArrayList<>(list.size());
            if (otherHwnd != 0L && list.size() > 1) {
                for (WindowCandidate c : list) {
                    if (c.hwnd != otherHwnd) filtered.add(c);
                }
            }
            if (filtered.isEmpty()) filtered.addAll(list);

            long cur = lockedHwnd != 0L ? lockedHwnd : activeHwnd;
            int idx = -1;
            for (int i = 0; i < filtered.size(); i++) {
                if (filtered.get(i).hwnd == cur) {
                    idx = i;
                    break;
                }
            }
            WindowCandidate next = filtered.get((idx + 1) % filtered.size());
            lockedHwnd = next.hwnd;
            activeTitle = next.title;
        } catch (Throwable ignored) {
        }
    }

    public void resetWindowLock() {
        lockedHwnd = 0L;
    }

    public boolean pollFrame(int[] outArgb) {
        if (!hasNewFrame.compareAndSet(true, false)) {
            return false;
        }
        int[] src = frontPixels.get();
        if (src != null && outArgb != null && outArgb.length == src.length) {
            System.arraycopy(src, 0, outArgb, 0, src.length);
            return true;
        }
        return false;
    }

    public void start() {
        if (running.getAndSet(true)) return;
        worker = new Thread(this::captureLoop, preferCompanion ? "Egg-ChromeCapture-2" : "Egg-ChromeCapture");
        worker.setDaemon(true);
        worker.start();
    }

    public void stop() {
        running.set(false);
        chromeFound.set(false);
        activeHwnd = 0L;
        activeTitle = "";
        if (worker != null) {
            worker.interrupt();
            worker = null;
        }
    }

    private void captureLoop() {
        int[] backBuffer = new int[TEX_W * TEX_H];
        while (running.get()) {
            long frameStart = System.nanoTime();
            boolean ok = false;
            if (NATIVE_OK) {
                try {
                    ok = captureOnce(backBuffer);
                } catch (Throwable ignored) {
                    ok = false;
                }
            }
            chromeFound.set(ok);
            if (!ok) {
                activeHwnd = 0L;
                activeTitle = "";
            } else {
                int[] copy = new int[TEX_W * TEX_H];
                System.arraycopy(backBuffer, 0, copy, 0, copy.length);
                frontPixels.set(copy);
                hasNewFrame.set(true);
            }
            long elapsedMs = (System.nanoTime() - frameStart) / 1_000_000L;
            long sleepMs = Math.max(8L, (1000L / Math.max(5, targetFps)) - elapsedMs);
            try {
                Thread.sleep(sleepMs);
            } catch (InterruptedException e) {
                break;
            }
        }
    }

    private boolean captureOnce(int[] outArgb) throws Throwable {
        try (Arena arena = Arena.ofConfined()) {
            WindowCandidate chosen = resolveTargetWindow(arena);
            if (chosen == null || chosen.hwnd == 0L) {
                return false;
            }
            MemorySegment hwnd = MemorySegment.ofAddress(chosen.hwnd);

            if (((int) isIconic.invokeExact(hwnd)) != 0 && showWindow != null) {
                int ignoredSw = (int) showWindow.invokeExact(hwnd, SW_SHOWNOACTIVATE);
            }

            MemorySegment rect = arena.allocate(16);
            if ((int) getWindowRect.invokeExact(hwnd, rect) == 0) {
                if (chosen.hwnd == lockedHwnd) lockedHwnd = 0L;
                return false;
            }
            int left = rect.get(ValueLayout.JAVA_INT, 0);
            int top = rect.get(ValueLayout.JAVA_INT, 4);
            int right = rect.get(ValueLayout.JAVA_INT, 8);
            int bottom = rect.get(ValueLayout.JAVA_INT, 12);
            int srcW = right - left;
            int srcH = bottom - top;
            if (srcW < 240 || srcH < 180 || srcW > 7680 || srcH > 4320) {
                return false;
            }

            boolean zoomed = ((int) isZoomed.invokeExact(hwnd)) != 0;
            int insetX = zoomed ? 0 : Math.min(7, srcW / 20);
            int insetBottom = zoomed ? 0 : Math.min(7, srcH / 20);
            int cW = Math.max(64, srcW - insetX * 2);
            int cH = Math.max(64, srcH - insetBottom);

            this.activeHwnd = chosen.hwnd;
            this.activeTitle = chosen.title;
            this.winLeft = left;
            this.winTop = top;
            this.cropInsetX = insetX;
            this.cropW = cW;
            this.cropH = cH;

            MemorySegment hdcScreen = (MemorySegment) getDC.invokeExact(MemorySegment.NULL);
            MemorySegment hdcMem = (MemorySegment) createCompatibleDC.invokeExact(hdcScreen);
            MemorySegment bmi = arena.allocate(40);
            bmi.set(ValueLayout.JAVA_INT, 0, 40);
            bmi.set(ValueLayout.JAVA_INT, 4, srcW);
            bmi.set(ValueLayout.JAVA_INT, 8, -srcH);
            bmi.set(ValueLayout.JAVA_SHORT, 12, (short) 1);
            bmi.set(ValueLayout.JAVA_SHORT, 14, (short) 32);
            bmi.set(ValueLayout.JAVA_INT, 16, BI_RGB);

            MemorySegment ppvBits = arena.allocate(ValueLayout.ADDRESS);
            MemorySegment hBitmap = (MemorySegment) createDIBSection.invokeExact(
                    hdcMem, bmi, DIB_RGB_COLORS, ppvBits, MemorySegment.NULL, 0);
            if (hBitmap.equals(MemorySegment.NULL)) {
                int ignoredDc = (int) deleteDC.invokeExact(hdcMem);
                int ignoredRel = (int) releaseDC.invokeExact(MemorySegment.NULL, hdcScreen);
                return false;
            }

            MemorySegment oldObj = (MemorySegment) selectObject.invokeExact(hdcMem, hBitmap);
            try {
                int printed = (int) printWindow.invokeExact(hwnd, hdcMem, PW_RENDERFULLCONTENT);
                MemorySegment rawBits = ppvBits.get(ValueLayout.ADDRESS, 0)
                        .reinterpret((long) srcW * srcH * 4L, arena, null);

                boolean allBlack = (printed == 0) || isSampleAllBlack(rawBits, srcW, srcH);
                if (allBlack) {
                    int ignoredBlt = (int) bitBlt.invokeExact(hdcMem, 0, 0, srcW, srcH, hdcScreen, left, top, SRCCOPY);
                }

                for (int dy = 0; dy < TEX_H; dy++) {
                    int sy = (dy * cH) / TEX_H;
                    long rowOffset = (long) sy * srcW;
                    int dstRow = dy * TEX_W;
                    for (int dx = 0; dx < TEX_W; dx++) {
                        int sx = insetX + (dx * cW) / TEX_W;
                        int rgb = rawBits.get(ValueLayout.JAVA_INT, (rowOffset + sx) * 4L) & 0x00FFFFFF;
                        outArgb[dstRow + dx] = 0xFF000000 | rgb;
                    }
                }
                ambilightColors = extractAmbilightEdges(outArgb);
                applyRoundedMask(outArgb);
                return true;
            } finally {
                MemorySegment ignoredSel = (MemorySegment) selectObject.invokeExact(hdcMem, oldObj);
                int ignoredObj = (int) deleteObject.invokeExact(hBitmap);
                int ignoredDc = (int) deleteDC.invokeExact(hdcMem);
                int ignoredRel = (int) releaseDC.invokeExact(MemorySegment.NULL, hdcScreen);
            }
        }
    }

    private WindowCandidate resolveTargetWindow(Arena arena) throws Throwable {
        long lock = lockedHwnd;
        if (lock != 0L) {
            MemorySegment lockSeg = MemorySegment.ofAddress(lock);
            if ((int) isWindow.invokeExact(lockSeg) != 0 && (int) isWindowVisible.invokeExact(lockSeg) != 0) {
                MemorySegment textBuf = arena.allocate(512);
                int len = (int) getWindowTextW.invokeExact(lockSeg, textBuf, 250);
                String t = len > 0 ? readWide(textBuf, len) : activeTitle;
                return new WindowCandidate(lock, 0L, 0, t);
            }
            lockedHwnd = 0L;
        }

        List<WindowCandidate> candidates = collectCandidates(arena, preferredPid, preferCompanion, false);
        if (candidates.isEmpty()) return null;

        long ex = excludeHwnd;
        if (ex != 0L && candidates.size() > 1) {
            for (WindowCandidate c : candidates) {
                if (c.hwnd != ex) return c;
            }
        }
        return candidates.get(0);
    }

    private static List<WindowCandidate> collectCandidates(Arena arena, long targetPid,
                                                           boolean preferCompanion, boolean includeAllApps) throws Throwable {
        List<WindowCandidate> out = new ArrayList<>();
        MemorySegment textBuf = arena.allocate(512);
        MemorySegment classBuf = arena.allocate(256);
        MemorySegment rectBuf = arena.allocate(16);
        MemorySegment pidBuf = arena.allocate(4);

        MethodHandle cb = MethodHandles.lookup().findStatic(
                ChromeWindowCapture.class,
                "collectCallback",
                MethodType.methodType(int.class, MemorySegment.class, long.class,
                        List.class, MemorySegment.class, MemorySegment.class, MemorySegment.class,
                        MemorySegment.class, long.class, boolean.class, boolean.class));
        MethodHandle boundCb = MethodHandles.insertArguments(
                cb, 2, out, textBuf, classBuf, rectBuf, pidBuf, targetPid, preferCompanion, includeAllApps);
        MemorySegment upcall = Linker.nativeLinker().upcallStub(
                boundCb,
                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG),
                arena);
        int ignoredEnum = (int) enumWindows.invokeExact(upcall, 0L);

        out.sort(Comparator.comparingInt(c -> c.priority));
        return out;
    }

    @SuppressWarnings("unused")
    private static int collectCallback(MemorySegment hwnd, long lParam,
                                       List<WindowCandidate> out, MemorySegment textBuf, MemorySegment classBuf,
                                       MemorySegment rectBuf, MemorySegment pidBuf, long targetPid,
                                       boolean preferCompanion, boolean includeAllApps) {
        try {
            if ((int) isWindowVisible.invokeExact(hwnd) == 0) return 1;

            int clsLen = (int) getClassNameW.invokeExact(hwnd, classBuf, 120);
            if (clsLen <= 0) return 1;
            String cls = readWide(classBuf, clsLen);

            if ("Progman".equals(cls) || "WorkerW".equals(cls) || "Shell_TrayWnd".equals(cls)
                    || "Windows.UI.Core.CoreWindow".equals(cls)) {
                return 1;
            }

            int txtLen = (int) getWindowTextW.invokeExact(hwnd, textBuf, 250);
            if (txtLen <= 0) return 1;
            String title = readWide(textBuf, txtLen).trim();
            if (title.isEmpty()) return 1;
            String lower = title.toLowerCase(Locale.ROOT);

            if (lower.contains("antigravity") || lower.contains("intellij") || lower.contains("visual studio")
                    || lower.contains("lunar client") || lower.contains("minecraft")
                    || lower.equals("program manager") || lower.equals("default ime")
                    || lower.equals("msctfime ui") || lower.contains("geforce overlay")) {
                return 1;
            }

            int ignoredTid = (int) getWindowThreadProcessId.invokeExact(hwnd, pidBuf);
            long winPid = Integer.toUnsignedLong(pidBuf.get(ValueLayout.JAVA_INT, 0));
            boolean iconic = ((int) isIconic.invokeExact(hwnd)) != 0;
            if (iconic && (targetPid <= 0L || winPid != targetPid)) {
                return 1;
            }

            if ((int) getWindowRect.invokeExact(hwnd, rectBuf) == 0) return 1;
            int w = rectBuf.get(ValueLayout.JAVA_INT, 8) - rectBuf.get(ValueLayout.JAVA_INT, 0);
            int h = rectBuf.get(ValueLayout.JAVA_INT, 12) - rectBuf.get(ValueLayout.JAVA_INT, 4);
            if (w < 260 || h < 180) return 1;

            boolean isChromiumOrGecko = cls.contains("WidgetWin_1") || "MozillaWindowClass".equals(cls);
            boolean isBrowserTitle = lower.contains("chrome") || lower.contains("яндекс") || lower.contains("yandex")
                    || lower.contains("google") || lower.contains("edge") || lower.contains("opera")
                    || lower.contains("brave") || lower.contains("firefox") || lower.contains("youtube");
            boolean isCompanionTitle = lower.contains("discord") || lower.contains("telegram")
                    || lower.contains("spotify") || lower.contains("twitch") || lower.contains("vlc")
                    || lower.contains("steam");

            if (!isChromiumOrGecko && !isCompanionTitle && !includeAllApps) {
                return 1;
            }

            int prio;
            if (targetPid > 0L && winPid == targetPid) {
                prio = 0;
            } else if (preferCompanion) {
                if (isCompanionTitle) prio = 1;
                else if (isBrowserTitle) prio = 2;
                else if (isChromiumOrGecko) prio = 3;
                else prio = 4;
            } else {
                if (isBrowserTitle) prio = 1;
                else if (isChromiumOrGecko && !isCompanionTitle) prio = 2;
                else if (isCompanionTitle) prio = 3;
                else prio = 4;
            }

            out.add(new WindowCandidate(hwnd.address(), winPid, prio, title));
        } catch (Throwable ignored) {
        }
        return 1;
    }

    public void sendMouseMove(float u, float v, boolean leftHeld) {
        if (!NATIVE_OK || activeHwnd == 0L) return;
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment hwnd = MemorySegment.ofAddress(activeHwnd);
            if ((int) isWindow.invokeExact(hwnd) == 0) return;
            long lParam = toClientLParam(arena, hwnd, u, v);
            int ignored = (int) postMessageW.invokeExact(hwnd, WM_MOUSEMOVE, leftHeld ? 0x0001L : 0L, lParam);
        } catch (Throwable ignored) {
        }
    }

    public void sendMouseButton(float u, float v, int button, boolean down) {
        if (!NATIVE_OK || activeHwnd == 0L) return;
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment hwnd = MemorySegment.ofAddress(activeHwnd);
            if ((int) isWindow.invokeExact(hwnd) == 0) return;
            long lParam = toClientLParam(arena, hwnd, u, v);
            if (down) {
                int i1 = (int) postMessageW.invokeExact(hwnd, WM_ACTIVATE, 1L, 0L);
                int i2 = (int) postMessageW.invokeExact(hwnd, WM_SETFOCUS, 0L, 0L);
            }
            int iMove = (int) postMessageW.invokeExact(hwnd, WM_MOUSEMOVE, down && button == 0 ? 0x0001L : 0L, lParam);
            int msg;
            long wParam;
            if (button == 0) {
                msg = down ? WM_LBUTTONDOWN : WM_LBUTTONUP;
                wParam = down ? 0x0001L : 0L;
            } else {
                msg = down ? WM_RBUTTONDOWN : WM_RBUTTONUP;
                wParam = down ? 0x0002L : 0L;
            }
            int iBtn = (int) postMessageW.invokeExact(hwnd, msg, wParam, lParam);
        } catch (Throwable ignored) {
        }
    }

    public void sendMouseWheel(float u, float v, double vertical) {
        if (!NATIVE_OK || activeHwnd == 0L) return;
        try {
            MemorySegment hwnd = MemorySegment.ofAddress(activeHwnd);
            if ((int) isWindow.invokeExact(hwnd) == 0) return;
            int sx = winLeft + cropInsetX + Math.round(clamp01(u) * cropW);
            int sy = winTop + Math.round(clamp01(v) * cropH);
            int delta = (int) Math.round(vertical * 120.0);
            if (delta == 0) return;
            long wParam = (((long) delta) & 0xFFFFL) << 16;
            long lParam = (((long) sy & 0xFFFFL) << 16) | ((long) sx & 0xFFFFL);
            int ignored = (int) postMessageW.invokeExact(hwnd, WM_MOUSEWHEEL, wParam, lParam);
        } catch (Throwable ignored) {
        }
    }

    public void sendBrowserBack() {
        if (!NATIVE_OK || activeHwnd == 0L) return;
        try {
            MemorySegment hwnd = MemorySegment.ofAddress(activeHwnd);
            if ((int) isWindow.invokeExact(hwnd) == 0) return;
            int ignored = (int) postMessageW.invokeExact(hwnd, WM_APPCOMMAND, activeHwnd, 1L << 16);
        } catch (Throwable ignored) {
        }
    }

    public void sendBrowserRefresh() {
        sendVirtualKey(VK_F5, true);
        sendVirtualKey(VK_F5, false);
    }

    public void sendChar(char ch) {
        if (!NATIVE_OK || activeHwnd == 0L) return;
        try {
            MemorySegment hwnd = MemorySegment.ofAddress(activeHwnd);
            if ((int) isWindow.invokeExact(hwnd) == 0) return;
            int i1 = (int) postMessageW.invokeExact(hwnd, WM_ACTIVATE, 1L, 0L);
            int i2 = (int) postMessageW.invokeExact(hwnd, WM_SETFOCUS, 0L, 0L);
            int i3 = (int) postMessageW.invokeExact(hwnd, WM_CHAR, (long) ch, 1L);
        } catch (Throwable ignored) {
        }
    }

    public void sendVirtualKey(int vk, boolean down) {
        if (!NATIVE_OK || activeHwnd == 0L) return;
        try {
            MemorySegment hwnd = MemorySegment.ofAddress(activeHwnd);
            if ((int) isWindow.invokeExact(hwnd) == 0) return;
            if (down) {
                int i1 = (int) postMessageW.invokeExact(hwnd, WM_ACTIVATE, 1L, 0L);
                int i2 = (int) postMessageW.invokeExact(hwnd, WM_SETFOCUS, 0L, 0L);
            }
            int msg = down ? WM_KEYDOWN : WM_KEYUP;
            long lParam = down ? 1L : (1L | (1L << 30) | (1L << 31));
            int i3 = (int) postMessageW.invokeExact(hwnd, msg, (long) vk, lParam);
        } catch (Throwable ignored) {
        }
    }

    private long toClientLParam(Arena arena, MemorySegment hwnd, float u, float v) throws Throwable {
        int sx = winLeft + cropInsetX + Math.round(clamp01(u) * cropW);
        int sy = winTop + Math.round(clamp01(v) * cropH);
        MemorySegment pt = arena.allocate(8);
        pt.set(ValueLayout.JAVA_INT, 0, sx);
        pt.set(ValueLayout.JAVA_INT, 4, sy);
        int ok = (int) screenToClient.invokeExact(hwnd, pt);
        int cx = ok != 0 ? pt.get(ValueLayout.JAVA_INT, 0) : (sx - winLeft);
        int cy = ok != 0 ? pt.get(ValueLayout.JAVA_INT, 4) : (sy - winTop);
        return (((long) cy & 0xFFFFL) << 16) | ((long) cx & 0xFFFFL);
    }

    private static boolean isSampleAllBlack(MemorySegment rawBits, int w, int h) {
        int stepX = Math.max(1, w / 8);
        int stepY = Math.max(1, h / 4);
        for (int y = stepY / 2; y < h; y += stepY) {
            for (int x = stepX / 2; x < w; x += stepX) {
                int rgb = rawBits.get(ValueLayout.JAVA_INT, ((long) y * w + x) * 4L) & 0x00FFFFFF;
                if (rgb != 0) return false;
            }
        }
        return true;
    }

    private static int[] extractAmbilightEdges(int[] argb) {
        int left = sampleZone(argb, 24, 72, 110, TEX_H - 90);
        int right = sampleZone(argb, TEX_W - 72, TEX_W - 24, 110, TEX_H - 90);
        int top = sampleZone(argb, 140, TEX_W - 140, 90, 146);
        int bottom = sampleZone(argb, 140, TEX_W - 140, TEX_H - 96, TEX_H - 28);
        return new int[]{left, right, top, bottom};
    }

    private static int sampleZone(int[] argb, int x0, int x1, int y0, int y1) {
        long sr = 0, sg = 0, sb = 0, count = 0;
        for (int y = y0; y < y1; y += 8) {
            int row = y * TEX_W;
            for (int x = x0; x < x1; x += 8) {
                int c = argb[row + x];
                sr += (c >>> 16) & 0xFF;
                sg += (c >>> 8) & 0xFF;
                sb += c & 0xFF;
                count++;
            }
        }
        if (count == 0) return 0xFF1A2236;
        int r = (int) (sr / count);
        int g = (int) (sg / count);
        int b = (int) (sb / count);
        // Gentle vibrance boost & highlight cap so Ambilight glows richly without washing out white pages
        int avg = (r + g + b) / 3;
        r = Math.clamp(Math.round(avg + (r - avg) * 1.38f), 12, 235);
        g = Math.clamp(Math.round(avg + (g - avg) * 1.38f), 12, 235);
        b = Math.clamp(Math.round(avg + (b - avg) * 1.38f), 12, 235);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static String readWide(MemorySegment seg, int len) {
        char[] chars = new char[len];
        MemorySegment.copy(seg, ValueLayout.JAVA_CHAR, 0, chars, 0, len);
        return new String(chars);
    }

    /**
     * Minimal dark frosted glass standby frame shown when no target window is currently open.
     */
    public static void fillStandbyFrame(int[] outArgb, boolean secondary) {
        for (int i = 0; i < outArgb.length; i++) {
            outArgb[i] = secondary ? 0xFF12141E : 0xFF10131B;
        }
        int cx = TEX_W / 2;
        int cy = TEX_H / 2;
        if (secondary) {
            fillCircle(outArgb, cx - 24.0f, cy, 8.0f, 0xFF5865F2);
            fillCircle(outArgb, cx, cy, 8.0f, 0xFF2AABEE);
            fillCircle(outArgb, cx + 24.0f, cy, 8.0f, 0xFF1DB954);
        } else {
            fillCircle(outArgb, cx - 36.0f, cy, 8.0f, 0xFF4285F4);
            fillCircle(outArgb, cx - 12.0f, cy, 8.0f, 0xFFEA4335);
            fillCircle(outArgb, cx + 12.0f, cy, 8.0f, 0xFFFBBC05);
            fillCircle(outArgb, cx + 36.0f, cy, 8.0f, 0xFF34A853);
        }
        applyRoundedMask(outArgb);
    }

    private static void fillCircle(int[] pixels, float cx, float cy, float r, int rgb) {
        int x0 = Math.max(0, (int) Math.floor(cx - r - 1));
        int x1 = Math.min(TEX_W - 1, (int) Math.ceil(cx + r + 1));
        int y0 = Math.max(0, (int) Math.floor(cy - r - 1));
        int y1 = Math.min(TEX_H - 1, (int) Math.ceil(cy + r + 1));
        for (int y = y0; y <= y1; y++) {
            float dy = y + 0.5f - cy;
            int off = y * TEX_W;
            for (int x = x0; x <= x1; x++) {
                float dx = x + 0.5f - cx;
                float a = clamp01(r - (float) Math.hypot(dx, dy) + 0.5f);
                if (a > 0.0f) {
                    pixels[off + x] = 0xFF000000 | blendRgb(pixels[off + x], rgb, a);
                }
            }
        }
    }

    private static void applyRoundedMask(int[] pixels) {
        final float radius = 20.0f;
        final float halfW = TEX_W * 0.5f;
        final float halfH = TEX_H * 0.5f;
        final float innerX = halfW - radius;
        final float innerY = halfH - radius;

        for (int y = 0; y < TEX_H; y++) {
            float py = Math.abs(y + 0.5f - halfH) - innerY;
            int rowOff = y * TEX_W;
            for (int x = 0; x < TEX_W; x++) {
                float px = Math.abs(x + 0.5f - halfW) - innerX;
                if (px < -2.0f && py < -2.0f) continue;

                float dx = Math.max(px, 0.0f);
                float dy = Math.max(py, 0.0f);
                float dist = (float) Math.hypot(dx, dy) + Math.min(Math.max(px, py), 0.0f) - radius;
                float cov = clamp01(0.5f - dist);
                if (cov <= 0.0f) {
                    pixels[rowOff + x] = 0x00000000;
                    continue;
                }
                int col = pixels[rowOff + x];
                float rim = clamp01(1.2f - Math.abs(dist + 0.7f));
                if (rim > 0.01f) {
                    col = blendRgb(col, 0xC3CADA, rim * 0.25f);
                }
                int a = Math.round(cov * 255.0f);
                pixels[rowOff + x] = (a << 24) | (col & 0x00FFFFFF);
            }
        }
    }

    private static int blendRgb(int dst, int src, float t) {
        int dr = (dst >>> 16) & 0xFF;
        int dg = (dst >>> 8) & 0xFF;
        int db = dst & 0xFF;
        int sr = (src >>> 16) & 0xFF;
        int sg = (src >>> 8) & 0xFF;
        int sb = src & 0xFF;
        int r = Math.round(dr + (sr - dr) * t);
        int g = Math.round(dg + (sg - dg) * t);
        int b = Math.round(db + (sb - db) * t);
        return (r << 16) | (g << 8) | b;
    }

    private static float clamp01(float v) {
        return v < 0.0f ? 0.0f : Math.min(v, 1.0f);
    }

    private record WindowCandidate(long hwnd, long pid, int priority, String title) {}
}
