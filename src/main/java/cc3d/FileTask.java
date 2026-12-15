package cc3d;

import javax.swing.*;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;

/** Block edits while disk I/O runs on a worker, keeping the AWT event loop responsive. */
final class FileTask {
    private FileTask() {}

    static <T> T run(JFrame owner, String title, Callable<T> task) {
        var busy = new JDialog(owner, title, true);
        busy.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        busy.add(new JLabel(title + "...", SwingConstants.CENTER));
        busy.setSize(330, 100);
        busy.setLocationRelativeTo(owner);
        var worker = new SwingWorker<T, Void>() {
            @Override protected T doInBackground() throws Exception { return task.call(); }
            @Override protected void done() { busy.dispose(); }
        };
        worker.execute();
        busy.setVisible(true);
        try {
            return worker.get();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException ex) {
            JOptionPane.showMessageDialog(owner, ex.getCause().getMessage(), title + " failed", JOptionPane.ERROR_MESSAGE);
        }
        return null;
    }
}
