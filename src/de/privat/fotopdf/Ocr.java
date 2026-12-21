package de.privat.fotopdf;

import android.content.Context;
import android.graphics.Bitmap;
import com.googlecode.tesseract.android.*;
import java.io.*;
import java.util.*;

final class Ocr implements AutoCloseable {
    private static final int LINE = TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE;
    private final TessBaseAPI engine;

    static synchronized File models(Context context) throws IOException {
        File root = new File(context.getFilesDir(), "ocr-3.05");
        File directory = new File(root, "tessdata");
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException();
        for (String language : Arrays.asList("deu", "eng")) {
            File model = new File(directory, language + ".traineddata");
            if (model.isFile()) continue;
            File temporary = new File(directory, model.getName() + ".tmp");
            try (InputStream in = context.getAssets().open("tessdata/" + model.getName());
                 OutputStream out = new FileOutputStream(temporary)) {
                byte[] buffer = new byte[65536];
                int count;
                while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
            }
            if (!temporary.renameTo(model)) throw new IOException();
        }
        return root;
    }

    Ocr(Context context) throws IOException {
        File root = models(context);
        engine = new TessBaseAPI();
        if (!engine.init(root.getAbsolutePath() + "/", "deu+eng", TessBaseAPI.OEM_TESSERACT_ONLY)) {
            engine.end();
            throw new IOException("OCR initialization failed");
        }
    }

    String text(Bitmap image) {
        engine.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO);
        engine.setImage(image);
        String result = engine.getUTF8Text();
        if (result != null && !result.trim().isEmpty()) return result;
        engine.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT);
        engine.setImage(image);
        return engine.getUTF8Text();
    }

    List<JpegPdf.TextLine> lines(Bitmap image) {
        String recognized = text(image);
        List<JpegPdf.TextLine> lines = new ArrayList<>();
        if (recognized == null || recognized.trim().isEmpty()) return lines;
        ResultIterator iterator = engine.getResultIterator();
        if (iterator == null) return lines;
        try {
            iterator.begin();
            do {
                String text = iterator.getUTF8Text(LINE);
                int[] box = iterator.getBoundingBox(LINE);
                if (text != null && box != null && box.length == 4 && box[2] > box[0] && box[3] > box[1]) {
                    lines.add(new JpegPdf.TextLine(text.trim(), box[0], box[1], box[2], box[3]));
                }
            } while (iterator.next(LINE));
        } finally { iterator.delete(); }
        return lines;
    }

    @Override public void close() { engine.end(); }
}
