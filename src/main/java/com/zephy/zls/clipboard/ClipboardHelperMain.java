package com.zephy.zls.clipboard;

import javax.imageio.ImageIO;
import java.awt.Image;
import java.awt.Toolkit;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.ClipboardOwner;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.SystemFlavorMap;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;

public final class ClipboardHelperMain implements Transferable, ClipboardOwner {
    private static final DataFlavor PNG_FLAVOR = new DataFlavor("image/png; class=java.io.InputStream", "PNG Image");
    private static final int SET_ATTEMPTS = 10;

    private final byte[] png;
    private final Image image;
    private final CountDownLatch lostOwnership = new CountDownLatch(1);

    private ClipboardHelperMain(byte[] png, Image image) {
        this.png = png;
        this.image = image;
    }

    public static void main(String[] args) {
        PrintStream status = new PrintStream(System.out, true, StandardCharsets.UTF_8);
        boolean waitForOwnershipLoss = false;
        ClipboardHelperMain contents = null;
        try {
            byte[] png = System.in.readAllBytes();
            Image image = ImageIO.read(new ByteArrayInputStream(png));
            if (image == null) throw new IllegalArgumentException("input is not a PNG image");

            SystemFlavorMap flavorMap = (SystemFlavorMap) SystemFlavorMap.getDefaultFlavorMap();
            flavorMap.addUnencodedNativeForFlavor(PNG_FLAVOR, "PNG");
            flavorMap.addFlavorForUnencodedNative("PNG", PNG_FLAVOR);

            contents = new ClipboardHelperMain(png, image);
            setContents(Toolkit.getDefaultToolkit().getSystemClipboard(), contents);
            status.println("OK");
            waitForOwnershipLoss = isX11();
        } catch (Throwable t) {
            status.println("ERROR " + t);
        } finally {
            status.close();
        }

        try {
            if (waitForOwnershipLoss) contents.lostOwnership.await();
        } catch (InterruptedException ignored) {
        }
        System.exit(0);
    }

    private static void setContents(Clipboard clipboard, ClipboardHelperMain contents) throws InterruptedException {
        for (int attempt = 1; ; attempt++) {
            try {
                clipboard.setContents(contents, contents);
                return;
            } catch (IllegalStateException e) {
                if (attempt >= SET_ATTEMPTS) throw e;
                Thread.sleep(50);
            }
        }
    }

    private static boolean isX11() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        return !os.startsWith("windows") && !os.contains("mac");
    }

    @Override
    public void lostOwnership(Clipboard clipboard, Transferable contents) {
        lostOwnership.countDown();
    }

    @Override
    public DataFlavor[] getTransferDataFlavors() {
        return new DataFlavor[]{PNG_FLAVOR, DataFlavor.imageFlavor};
    }

    @Override
    public boolean isDataFlavorSupported(DataFlavor flavor) {
        return PNG_FLAVOR.equals(flavor) || DataFlavor.imageFlavor.equals(flavor);
    }

    @Override
    public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
        if (PNG_FLAVOR.equals(flavor)) return (InputStream) new ByteArrayInputStream(png);
        if (DataFlavor.imageFlavor.equals(flavor)) return image;
        throw new UnsupportedFlavorException(flavor);
    }
}
