package net.minecraft.src;

import java.awt.Image;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;

/**
 * mcplus: clicking the file name in "Saved screenshot as ..." copies the picture itself to the clipboard, ready to
 * paste into a chat app. The copy runs on its own thread (reading a big PNG takes a moment); its result shows in chat
 * on the next frame. Where the system clipboard can't take pictures (some Linux sessions) it says so and nothing else
 * happens.
 */
final class McplusScreenshotClip {
    private static final Pattern NAME = Pattern.compile("\\d{4}-\\d\\d-\\d\\d_\\d\\d\\.\\d\\d\\.\\d\\d(_\\d+)?\\.png");
    /** The last screenshot taken this session, kept so copying it needn't read the file again. */
    private static volatile File lastFile;
    private static volatile BufferedImage lastImage;
    /** A finished copy's chat message, shown by the main thread. */
    private static volatile String done;

    private McplusScreenshotClip() {
    }

    static void saved(File f, BufferedImage img) {
        lastFile = f;
        lastImage = img;
    }

    /** The screenshot file a clicked chat word names, or null. */
    static File fileFor(Minecraft mc, String word) {
        if (word == null) {
            return null;
        }
        String w = StringUtils.stripControlCodes(word).trim();
        if (!NAME.matcher(w).matches()) {
            return null;
        }
        File f = new File(new File(mc.mcDataDir, "screenshots"), w);
        return f.isFile() ? f : null;
    }

    static void copy(final File f) {
        Thread t = new Thread(() -> {
            try {
                BufferedImage img = f.equals(lastFile) && lastImage != null ? lastImage : ImageIO.read(f);
                if (img == null) {
                    throw new IllegalStateException("not a picture");
                }
                final Image picture = img;
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new Transferable() {
                    @Override
                    public DataFlavor[] getTransferDataFlavors() {
                        return new DataFlavor[] {DataFlavor.imageFlavor};
                    }

                    @Override
                    public boolean isDataFlavorSupported(DataFlavor flavor) {
                        return DataFlavor.imageFlavor.equals(flavor);
                    }

                    @Override
                    public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
                        if (!this.isDataFlavorSupported(flavor)) {
                            throw new UnsupportedFlavorException(flavor);
                        }
                        return picture;
                    }
                }, null);
                done = "\u00a77Copied screenshot to clipboard: \u00a7f" + f.getName();
            } catch (Throwable e) {
                Minecraft.getMinecraft().getLogAgent().logWarning("mcplus: couldn't copy screenshot: " + e);
                done = "\u00a77Couldn't copy the screenshot here (the system clipboard refused it)";
            }
        }, "Screenshot copy");
        t.setDaemon(true);
        t.start();
    }

    /** A finished copy's message, taken (the screenshot gallery shows it itself); null if none. */
    static String take() {
        String m = done;
        done = null;
        return m;
    }

    /** Main thread, every frame: shows a finished copy's message. */
    static void flush(GuiNewChat chat) {
        String m = done;
        if (m != null) {
            done = null;
            chat.printChatMessageWithOptionalDeletion(m, 0x6d637063);
        }
    }
}
