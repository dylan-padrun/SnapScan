package de.privat.fotopdf;

import com.tom_roush.pdfbox.io.MemoryUsageSetting;
import com.tom_roush.pdfbox.pdmodel.*;
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.*;
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionGoTo;
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.*;
import java.io.*;
import java.util.Iterator;

/** One pass over the page tree, keeping just one output document open. */
final class PageWriter {
    interface Sink {
        void progress(int done,int total) throws IOException;
        void save(PDDocument output,int part) throws IOException;
    }

    static void write(File source,PagePlan plan,File cache,Sink sink) throws IOException {
        MemoryUsageSetting memory=MemoryUsageSetting.setupTempFileOnly().setTempDir(cache);
        try (PDDocument input=PDDocument.load(source,memory)) {
            if (input.isEncrypted() || input.getNumberOfPages()!=plan.size) throw new IOException();
            Iterator<PDPage> pages=input.getPages().iterator();
            int[] starts=plan.splitting ? plan.starts() : new int[]{0};
            int total=plan.splitting ? plan.size : plan.selected.cardinality();
            int done=0;
            for (int part=0; part<starts.length; part++) {
                int end=part+1<starts.length ? starts[part+1] : plan.size;
                try (PDDocument output=new PDDocument(memory)) {
                    for (int i=starts[part];i<end;i++) {
                        PDPage page=pages.next();
                        if (!plan.splitting && !plan.selected.get(i)) continue;
                        sink.progress(done++,total);
                        PDPage copy=output.importPage(page);
                        if (page.getResources()!=null) copy.setResources(page.getResources());
                        // Avoid pulling the source page tree into a subset through internal links.
                        for (PDAnnotation annotation:copy.getAnnotations()) {
                            annotation.setPage(null);
                            if (!(annotation instanceof PDAnnotationLink)) continue;
                            PDAnnotationLink link=(PDAnnotationLink)annotation;
                            PDDestination dest=link.getDestination();
                            if (dest==null && link.getAction() instanceof PDActionGoTo)
                                dest=((PDActionGoTo)link.getAction()).getDestination();
                            if (dest instanceof PDPageDestination) ((PDPageDestination)dest).setPage(null);
                        }
                    }
                    if (output.getNumberOfPages()==0) throw new IOException();
                    sink.save(output,part);
                }
            }
            sink.progress(total,total);
        }
    }
}
