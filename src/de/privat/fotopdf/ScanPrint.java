package de.privat.fotopdf;

import android.os.*;
import android.print.*;
import java.io.*;
import java.util.*;

final class ScanPrint extends PrintDocumentAdapter {
    private final String title;
    private final List<JpegPdf.Page> pages;
    private PrintAttributes attributes;

    private final String error;

    ScanPrint(String title,List<JpegPdf.Page> pages,String error) {
        this.error=error;
        this.title=title;
        this.pages=pages;
    }

    @Override public void onLayout(PrintAttributes old, PrintAttributes current, CancellationSignal cancel,
            LayoutResultCallback callback, Bundle extras) {
        if (cancel.isCanceled()) { callback.onLayoutCancelled(); return; }
        attributes=current;
        callback.onLayoutFinished(new PrintDocumentInfo.Builder(title)
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).setPageCount(pages.size()).build(),
            !current.equals(old));
    }

    @Override public void onWrite(PageRange[] ranges, ParcelFileDescriptor target, CancellationSignal cancel,
            WriteResultCallback callback) {
        PrintAttributes layout=attributes;
        Thread task=new Thread(() -> {
            List<JpegPdf.Page> selected=new ArrayList<>();
            List<PageRange> written=new ArrayList<>();
            try (OutputStream out=new BufferedOutputStream(new ParcelFileDescriptor.AutoCloseOutputStream(target))) {
                for (int i=0;i<pages.size();i++) {
                    for (PageRange range:ranges) {
                        if (i>=range.getStart() && i<=range.getEnd()) {
                            selected.add(pages.get(i));
                            written.add(new PageRange(i,i));
                            break;
                        }
                    }
                }
                PrintAttributes.MediaSize sheet=layout.getMediaSize();
                PrintAttributes.Margins m=layout.getMinMargins();
                int margin=m==null ? 0 : Math.max(Math.max(m.getLeftMils(),m.getRightMils()),
                    Math.max(m.getTopMils(),m.getBottomMils()));
                new JpegPdf(out).write(selected,sheet.getWidthMils()*72/1000,sheet.getHeightMils()*72/1000,
                    Math.max(12,(margin*72+999)/1000));
            } catch (IOException | RuntimeException e) {
                if (cancel.isCanceled()) callback.onWriteCancelled();
                else callback.onWriteFailed(error);
                return;
            }
            if (cancel.isCanceled()) callback.onWriteCancelled();
            else callback.onWriteFinished(written.toArray(new PageRange[0]));
        });
        cancel.setOnCancelListener(task::interrupt);
        task.start();
    }
}
