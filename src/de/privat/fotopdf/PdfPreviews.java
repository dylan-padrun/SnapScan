package de.privat.fotopdf;

import android.graphics.*;
import android.graphics.pdf.PdfRenderer;
import android.os.ParcelFileDescriptor;
import android.util.LruCache;
import android.widget.ImageView;
import java.io.*;
import java.util.concurrent.*;

/** PdfRenderer allows one open page. All access, including close, runs on one worker. */
final class PdfPreviews {
    private final ThreadPoolExecutor worker=new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,
        new LinkedBlockingQueue<>());
    private final LruCache<Integer,Bitmap> thumbnails=new LruCache<Integer,Bitmap>(12*1024*1024) {
        @Override protected int sizeOf(Integer key,Bitmap value) { return value.getByteCount(); }
    };
    private PdfRenderer renderer;
    private volatile int generation;

    int open(File input) throws IOException {
        ParcelFileDescriptor fd=ParcelFileDescriptor.open(input,ParcelFileDescriptor.MODE_READ_ONLY);
        try {
            renderer=new PdfRenderer(fd);
            return renderer.getPageCount();
        } catch (IOException | RuntimeException e) {
            fd.close();
            throw e;
        }
    }

    void reset() {
        generation++;
        worker.getQueue().clear();
    }

    void close() {
        reset();
        worker.execute(() -> {
            if (renderer!=null) renderer.close();
            thumbnails.evictAll();
        });
        worker.shutdown();
    }

    private Bitmap render(int index,boolean large) {
        if (!large) {
            Bitmap cached=thumbnails.get(index);
            if (cached!=null) return cached;
        }
        try (PdfRenderer.Page page=renderer.openPage(index)) {
            float scale=(large?1900f:400f)/Math.max(page.getWidth(),page.getHeight());
            Bitmap bitmap=Bitmap.createBitmap(Math.max(1,Math.round(page.getWidth()*scale)),
                Math.max(1,Math.round(page.getHeight()*scale)),Bitmap.Config.ARGB_8888);
            bitmap.eraseColor(Color.WHITE);
            page.render(bitmap,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
            if (!large) thumbnails.put(index,bitmap);
            return bitmap;
        } catch (RuntimeException e) { return null; }
    }

    void load(ImageView view,int page,boolean large) {
        int token=generation;
        if (view.getTag() instanceof Runnable) worker.remove((Runnable)view.getTag());
        Bitmap cached=thumbnails.get(page);
        view.setImageBitmap(cached);
        view.setTag(null);
        if (!large && cached!=null) return;
        Runnable request=new Runnable() {
            @Override public void run() {
                if (generation!=token) return;
                Bitmap result=render(page,large);
                view.post(() -> {
                    if (generation!=token || view.getTag()!=this) return;
                    if (result!=null) view.setImageBitmap(result);
                    else if (cached==null) {
                        view.setImageResource(android.R.drawable.ic_dialog_alert);
                        view.setContentDescription(view.getContext().getString(R.string.preview_failed));
                    }
                });
            }
        };
        view.setTag(request);
        // Wait for layout and skip measurement passes and recycled cells.
        view.post(() -> {
            if (generation==token && view.getTag()==request && view.isShown() && !worker.isShutdown())
                worker.execute(request);
        });
    }

    void prefetch(int page) {
        if (worker.isShutdown() || worker.getQueue().size()>16 || thumbnails.get(page)!=null) return;
        int token=generation;
        worker.execute(() -> { if (generation==token) render(page,false); });
    }
}
