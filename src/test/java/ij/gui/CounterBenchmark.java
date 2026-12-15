package ij.gui;

import cc3d.model.Category;
import cc3d.model.MarkerStore;
import cc3d.render.MarkerLayer;
import ij.ImagePlus;
import ij.ImageStack;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.Random;
import java.util.function.IntSupplier;

/** Manual performance probe, deliberately outside the unit-test suite. */
public final class CounterBenchmark {
    private static final int N = 5000, DEPTH = 40;
    private static final com.sun.management.ThreadMXBean THREADS =
            (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
    private static volatile int sink;

    private static final class Stack extends ImagePlus {
        final ImageCanvas canvas;
        Stack() {
            super("Benchmark", ImageStack.create(1024, 768, DEPTH, 8));
            canvas = new ImageCanvas(this);
            setZ(20);
        }
        @Override public ImageCanvas getCanvas() { return canvas; }
    }

    private static void measure(String label, int repeats, IntSupplier task) {
        long[] ns = new long[60];
        for (int i = 0; i < 15; i++) sink = task.getAsInt();
        long before = THREADS.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < ns.length; i++) {
            long start = System.nanoTime();
            int result = 0;
            for (int j = 0; j < repeats; j++) result += task.getAsInt();
            ns[i] = (System.nanoTime() - start) / repeats;
            sink = result;
        }
        long bytes = THREADS.getCurrentThreadAllocatedBytes() - before;
        Arrays.sort(ns);
        System.out.printf("%-15s median %.3f us   p95 %.3f us   %.1f B/call%n",
                label, ns[29] / 1000., ns[56] / 1000., (double) bytes / ns.length / repeats);
    }

    private static long heap() {
        System.gc();
        return Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
    }

    public static void main(String[] args) {
        var image = new Stack();
        var canvas = image.canvas;
        var screen = new BufferedImage(1024,768,BufferedImage.TYPE_INT_RGB);
        var g = screen.createGraphics();
        var store = new MarkerStore(1024,768,DEPTH);
        var random = new Random(12345);
        var layer = MarkerLayer.attach(image,store);
        long before = heap();
        for (int i = 0; i < 20; i++) {
            store.addCategory(new Category("c"+i,"Tag "+i,Category.Type.INTEGER,Color.CYAN));
        }
        for (int i = 0; i < N; i++) {
            int id = store.add(random.nextInt(1024),random.nextInt(768),1 + i % DEPTH).id();
            for (var c : store.categories()) if (random.nextBoolean()) store.setValue(id, c.id(), random.nextInt(10));
        }
        System.out.printf("Approximate retained heap change %,d bytes%n", heap() - before);
        measure("next filtered", 1000, () -> store.adjacent(50,"c1",true,true).orElse(-1));
        for (String label : new String[]{"distributed", "show all", "dense"}) {
            boolean all = label.equals("show all");
            if (label.equals("dense")) for (var m : store.inCreationOrder()) store.move(m.id(),m.x(),m.y(),20);
            layer.setVisibility(2,all,false);
            System.out.println(label);
            measure("candidate scan",100, () -> {
                int[] count = {0};
                store.forEachNear(20,all ? DEPTH : 2,m -> count[0]++);
                return count[0];
            });
            measure("hit",10,() -> layer.hit(canvas,50,100,20));
            measure("paint",1,() -> {
                canvas.drawOverlay(g);
                return screen.getRGB(512,384);
            });
        }
        g.dispose();
        layer.detach(image);
    }
}
