package dev.kitsuya.rpc;

import com.sun.jna.platform.win32.*;
import com.sun.jna.ptr.IntByReference;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.ByteChannel;

// Minecraft ships JNA. Avoid pending synchronous reads that block writes on the same handle.
final class WindowsPipe implements ByteChannel {
    private final Kernel32 kernel = Kernel32.INSTANCE;
    private final WinNT.HANDLE handle;
    private volatile boolean open = true;

    WindowsPipe(String name) throws IOException {
        handle = kernel.CreateFile("\\\\.\\pipe\\" + name, WinNT.GENERIC_READ | WinNT.GENERIC_WRITE,
                0, null, WinNT.OPEN_EXISTING, 0, null);
        if (WinBase.INVALID_HANDLE_VALUE.equals(handle)) throw new IOException();
    }

    public boolean isOpen() { return open; }
    public synchronized void close() {
        if (open) kernel.CloseHandle(handle);
        open = false;
    }

    public int read(ByteBuffer buffer) throws IOException {
        var count = new IntByReference();
        while (open) {
            synchronized (this) {
                if (!open || !kernel.PeekNamedPipe(handle, null, 0, null, count, null)) return -1;
                if (count.getValue() > 0) {
                    byte[] bytes = new byte[Math.min(buffer.remaining(), count.getValue())];
                    if (!kernel.ReadFile(handle, bytes, bytes.length, count, null)) return -1;
                    buffer.put(bytes, 0, count.getValue());
                    return count.getValue();
                }
            }
            try { Thread.sleep(100); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); return -1; }
        }
        return -1;
    }

    public synchronized int write(ByteBuffer buffer) throws IOException {
        var count = new IntByReference();
        byte[] bytes = new byte[buffer.remaining()];
        buffer.duplicate().get(bytes);
        if (!open || !kernel.WriteFile(handle, bytes, bytes.length, count, null) || count.getValue() <= 0)
            throw new IOException();
        buffer.position(buffer.position()+count.getValue());
        return count.getValue();
    }
}
