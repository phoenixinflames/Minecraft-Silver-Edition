package net.minecraft.src;

import java.awt.BorderLayout;
import java.awt.datatransfer.DataFlavor;
import java.awt.dnd.DnDConstants;
import java.awt.dnd.DropTarget;
import java.awt.dnd.DropTargetAdapter;
import java.awt.dnd.DropTargetDropEvent;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import javax.swing.filechooser.FileNameExtensionFilter;

/**
 * mcplus: Import World. The game's own window can't take dropped files, so Select World's Import World button opens a
 * small window that can (it has a Choose button too). Dropped worlds are copied in the background, the window says how
 * it went and the world list picks them up.
 */
public class GuiMcplusImport {
    private final Minecraft mc;
    private volatile javax.swing.JLabel label;
    private String shown = "";
    private final Queue<File> files = new ConcurrentLinkedQueue<File>();
    private final List<String> added = new ArrayList<String>();
    private volatile JFrame window;
    private volatile boolean closed;
    private volatile boolean failed;
    private volatile McplusWorldImport running;
    private volatile String current;
    private volatile String error;

    /** Copies worlds in; its window is only there once show() is called. */
    public GuiMcplusImport(Minecraft mc) {
        this.mc = mc;
    }

    void show() {
        if (!this.isOpen()) {
            SwingUtilities.invokeLater(this::open);
        }
    }

    private void open() {
        try {
            if (this.closed) {
                return;
            }
            final JFrame f = new JFrame("Import World");
            JLabel l = new JLabel("<html><center>Drop a world folder or a .zip here</center></html>", JLabel.CENTER);
            l.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12), BorderFactory.createDashedBorder(null, 2.0F, 5.0F, 4.0F, true)));
            l.setFont(l.getFont().deriveFont(16.0F));
            JButton b = new JButton("Choose a World...");
            b.addActionListener(e -> this.choose(f));
            f.add(l, BorderLayout.CENTER);
            f.add(b, BorderLayout.SOUTH);
            DropTargetAdapter drop = new DropTargetAdapter() {
                @Override
                public void drop(DropTargetDropEvent e) {
                    try {
                        e.acceptDrop(DnDConstants.ACTION_COPY);
                        for (Object o : (List<?>) e.getTransferable().getTransferData(DataFlavor.javaFileListFlavor)) {
                            GuiMcplusImport.this.files.add((File) o);
                        }
                        e.dropComplete(true);
                    } catch (Exception x) {
                        e.dropComplete(false);
                        GuiMcplusImport.this.error = "That couldn't be dropped here.";
                    }
                }
            };
            new DropTarget(l, DnDConstants.ACTION_COPY, drop);
            f.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
            f.setSize(380, 220);
            f.setLocationRelativeTo(null);
            f.setAlwaysOnTop(true);
            if (System.getProperty("mcplus.autotest") != null) { // self-test: out of sight, and the player's window keeps its focus
                f.setFocusableWindowState(false);
                f.setLocation(-4000, -4000);
            }
            this.label = l;
            this.window = f;
            f.setVisible(true);
            if (this.closed) {
                f.dispose();
            }
        } catch (Throwable e) { // no desktop to open a window on
            this.failed = true;
        }
    }

    private void choose(JFrame f) {
        JFileChooser c = new JFileChooser();
        c.setFileSelectionMode(JFileChooser.FILES_AND_DIRECTORIES);
        c.setMultiSelectionEnabled(true);
        c.setDialogTitle("Choose a World (its folder or a .zip)");
        c.setFileFilter(new FileNameExtensionFilter("Worlds (folders and .zip files)", "zip"));
        if (c.showOpenDialog(f) == JFileChooser.APPROVE_OPTION) {
            this.files.addAll(Arrays.asList(c.getSelectedFiles()));
        }
    }

    /** Starts copying a world (also used by the self-test). */
    void add(File f) {
        this.files.add(f);
    }

    boolean idle() {
        return this.running == null && this.files.isEmpty();
    }

    List<String> addedWorlds() {
        return this.added;
    }

    String error() {
        return this.error;
    }

    /** Every tick of the world list: starts the next copy and puts the state in the window. */
    void tick() {
        this.status();
        if (this.running == null && !this.files.isEmpty()) {
            final File f = this.files.poll();
            final McplusWorldImport in = new McplusWorldImport();
            final File saves = new File(this.mc.mcDataDir, "saves");
            this.error = null;
            this.current = f.getName();
            this.running = in;
            Thread t = new Thread(() -> {
                McplusWorldImport.Result r;
                try {
                    r = in.add(f, saves);
                } catch (Throwable e) {
                    r = new McplusWorldImport.Result(null, "Couldn't copy that world (" + e + ").");
                }
                if (r.folder != null) {
                    synchronized (this.added) {
                        this.added.add(r.folder);
                    }
                } else {
                    this.error = r.error;
                }
                this.running = null;
            }, "World import");
            t.setDaemon(true);
            t.start();
        }
    }

    /** What to say on the world list itself: how a world dropped on the game's window is getting on. */
    String message() {
        return this.isOpen() || this.running == null && this.error == null && this.addedWorlds().isEmpty() ? null : this.text();
    }

    private void status() {
        String t = this.text();
        final javax.swing.JLabel l = this.label;
        if (l != null && !t.equals(this.shown)) {
            this.shown = t;
            final String text = "<html><center>" + t.replace("&", "&amp;").replace("<", "&lt;") + "</center></html>";
            SwingUtilities.invokeLater(() -> l.setText(text));
        }
    }

    private String text() {
        String t;
        McplusWorldImport r = this.running;
        String e = this.error;
        if (r != null) {
            t = "Copying " + this.current + "... " + McplusWorldSync.sizeText(r.done);
        } else if (e != null) {
            t = e;
        } else {
            synchronized (this.added) {
                t = this.added.isEmpty() ? "Drop a world folder or a .zip here" : "Added: " + this.added.get(this.added.size() - 1);
            }
        }
        return t;
    }

    /** The list's screen closed. */
    void close() {
        this.closed = true;
        McplusWorldImport r = this.running;
        if (r != null) {
            r.cancel = true;
        }
        final JFrame f = this.window;
        if (f != null) {
            SwingUtilities.invokeLater(f::dispose);
        }
    }

    boolean isOpen() {
        JFrame f = this.window;
        return f != null && f.isShowing();
    }
}
