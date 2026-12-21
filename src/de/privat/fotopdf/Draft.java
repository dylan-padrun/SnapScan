package de.privat.fotopdf;

import android.content.Context;
import android.util.AtomicFile;
import java.io.*;

final class Draft {
    static File folder(Context context) {
        return new File(context.getFilesDir(), "draft");
    }

    private final AtomicFile state;

    Draft(Context context) {
        state = new AtomicFile(new File(context.getFilesDir(), "draft.dat"));
    }

    DraftBook load() throws IOException {
        if (!state.getBaseFile().exists() && !new File(state.getBaseFile()+".bak").exists()) return new DraftBook();
        try (ObjectInputStream in = new ObjectInputStream(state.openRead())) {
            return DraftBook.read(in, state.getBaseFile().lastModified());
        } catch (IOException | ClassNotFoundException | ClassCastException error) {
            throw new IOException(error);
        }
    }

    void save(DraftBook book) throws IOException {
        FileOutputStream file = state.startWrite();
        try {
            ObjectOutputStream out = new ObjectOutputStream(file);
            out.writeObject(book);
            out.flush();
            state.finishWrite(file);
        } catch (IOException error) {
            state.failWrite(file);
            throw error;
        }
    }
}
