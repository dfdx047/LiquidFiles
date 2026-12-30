// SPDX-License-Identifier: MIT
// Copyright (c) 2026 DFD (dfdx047)

package com.liquidfiles.injected;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.os.Build;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract.Document;
import android.provider.DocumentsContract.Root;
import android.provider.DocumentsProvider;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.Locale;

/**
 * DocumentsProvider leve injetado pelo LiquidFiles dentro de APKs de terceiros
 * para expor os diretórios internos (/data/data/<pkg>) e externos
 * (/Android/data/<pkg>) do aplicativo diretamente via SAF.
 */
public class InjectedDocumentsProvider extends DocumentsProvider {

    private static final String[] DEFAULT_ROOT_PROJECTION = new String[] {
        Root.COLUMN_ROOT_ID,
        Root.COLUMN_MIME_TYPES,
        Root.COLUMN_FLAGS,
        Root.COLUMN_ICON,
        Root.COLUMN_TITLE,
        Root.COLUMN_SUMMARY,
        Root.COLUMN_DOCUMENT_ID,
        Root.COLUMN_AVAILABLE_BYTES,
    };

    private static final String[] DEFAULT_DOCUMENT_PROJECTION = new String[] {
        Document.COLUMN_DOCUMENT_ID,
        Document.COLUMN_MIME_TYPE,
        Document.COLUMN_DISPLAY_NAME,
        Document.COLUMN_LAST_MODIFIED,
        Document.COLUMN_FLAGS,
        Document.COLUMN_SIZE,
    };

    private static final String ROOT_DATA_ID = "liquidfiles_data";
    private static final String ROOT_EXT_ID = "liquidfiles_ext";

    @Override
    public boolean onCreate() {
        return true;
    }

    private File getInternalDataRoot() {
        Context ctx = getContext();
        if (ctx == null) return null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            File dataDir = ctx.getDataDir();
            if (dataDir != null) return dataDir;
        }
        File filesDir = ctx.getFilesDir();
        return filesDir != null ? filesDir.getParentFile() : null;
    }

    private File getExternalAppRoot() {
        Context ctx = getContext();
        if (ctx == null) return null;
        File extFiles = ctx.getExternalFilesDir(null);
        if (extFiles != null) {
            File parent = extFiles.getParentFile();
            if (parent != null) return parent;
        }
        return extFiles;
    }

    private String getAppDisplayLabel() {
        Context ctx = getContext();
        if (ctx == null) return "App";
        try {
            ApplicationInfo ai = ctx.getApplicationInfo();
            CharSequence label = ai.loadLabel(ctx.getPackageManager());
            if (label != null && label.length() > 0) return label.toString();
        } catch (Throwable ignored) {
        }
        return ctx.getPackageName();
    }

    private File resolveDocId(String documentId) throws FileNotFoundException {
        if (documentId == null) throw new FileNotFoundException("Missing documentId");
        File root;
        String rel;
        if (ROOT_DATA_ID.equals(documentId) || documentId.startsWith(ROOT_DATA_ID + ":")) {
            root = getInternalDataRoot();
            rel = documentId.length() > ROOT_DATA_ID.length()
                ? documentId.substring(ROOT_DATA_ID.length() + 1)
                : "";
        } else if (ROOT_EXT_ID.equals(documentId) || documentId.startsWith(ROOT_EXT_ID + ":")) {
            root = getExternalAppRoot();
            rel = documentId.length() > ROOT_EXT_ID.length()
                ? documentId.substring(ROOT_EXT_ID.length() + 1)
                : "";
        } else {
            throw new FileNotFoundException("Invalid documentId: " + documentId);
        }
        if (root == null) throw new FileNotFoundException("Root unavailable");
        try {
            String canonRoot = root.getCanonicalPath();
            File target = rel.isEmpty() ? root : new File(root, rel);
            String canonTarget = target.getCanonicalPath();
            if (!canonTarget.equals(canonRoot) && !canonTarget.startsWith(canonRoot + File.separator)) {
                throw new FileNotFoundException("Access outside root denied");
            }
            return target;
        } catch (IOException e) {
            throw new FileNotFoundException(e.getMessage());
        }
    }

    private String docIdForChild(String parentDocId, String name) {
        if (ROOT_DATA_ID.equals(parentDocId) || ROOT_EXT_ID.equals(parentDocId)) {
            return parentDocId + ":" + name;
        }
        return parentDocId + "/" + name;
    }

    private String docIdForFile(File target) throws FileNotFoundException {
        try {
            String canonTarget = target.getCanonicalPath();
            File dataRoot = getInternalDataRoot();
            if (dataRoot != null) {
                String canonData = dataRoot.getCanonicalPath();
                if (canonTarget.equals(canonData)) return ROOT_DATA_ID;
                if (canonTarget.startsWith(canonData + File.separator)) {
                    String rel = canonTarget.substring(canonData.length() + 1).replace(File.separatorChar, '/');
                    return ROOT_DATA_ID + ":" + rel;
                }
            }
            File extRoot = getExternalAppRoot();
            if (extRoot != null) {
                String canonExt = extRoot.getCanonicalPath();
                if (canonTarget.equals(canonExt)) return ROOT_EXT_ID;
                if (canonTarget.startsWith(canonExt + File.separator)) {
                    String rel = canonTarget.substring(canonExt.length() + 1).replace(File.separatorChar, '/');
                    return ROOT_EXT_ID + ":" + rel;
                }
            }
        } catch (IOException e) {
            throw new FileNotFoundException(e.getMessage());
        }
        throw new FileNotFoundException("File not under exposed roots");
    }

    @Override
    public Cursor queryRoots(String[] projection) throws FileNotFoundException {
        MatrixCursor result = new MatrixCursor(
            projection != null ? projection : DEFAULT_ROOT_PROJECTION
        );
        Context ctx = getContext();
        int icon = ctx != null ? ctx.getApplicationInfo().icon : 0;
        String label = getAppDisplayLabel();

        File dataRoot = getInternalDataRoot();
        if (dataRoot != null) {
            MatrixCursor.RowBuilder row = result.newRow();
            row.add(Root.COLUMN_ROOT_ID, ROOT_DATA_ID);
            row.add(Root.COLUMN_DOCUMENT_ID, ROOT_DATA_ID);
            row.add(Root.COLUMN_TITLE, label + " (Data)");
            row.add(Root.COLUMN_SUMMARY, ctx != null ? ctx.getPackageName() + " · /data/data" : "/data/data");
            row.add(Root.COLUMN_MIME_TYPES, "*/*");
            row.add(Root.COLUMN_FLAGS, Root.FLAG_SUPPORTS_CREATE | Root.FLAG_SUPPORTS_IS_CHILD | Root.FLAG_LOCAL_ONLY);
            row.add(Root.COLUMN_ICON, icon);
            row.add(Root.COLUMN_AVAILABLE_BYTES, dataRoot.getFreeSpace());
        }

        File extRoot = getExternalAppRoot();
        if (extRoot != null) {
            MatrixCursor.RowBuilder row = result.newRow();
            row.add(Root.COLUMN_ROOT_ID, ROOT_EXT_ID);
            row.add(Root.COLUMN_DOCUMENT_ID, ROOT_EXT_ID);
            row.add(Root.COLUMN_TITLE, label + " (Android/data)");
            row.add(Root.COLUMN_SUMMARY, ctx != null ? ctx.getPackageName() + " · Android/data" : "Android/data");
            row.add(Root.COLUMN_MIME_TYPES, "*/*");
            row.add(Root.COLUMN_FLAGS, Root.FLAG_SUPPORTS_CREATE | Root.FLAG_SUPPORTS_IS_CHILD | Root.FLAG_LOCAL_ONLY);
            row.add(Root.COLUMN_ICON, icon);
            row.add(Root.COLUMN_AVAILABLE_BYTES, extRoot.getFreeSpace());
        }
        return result;
    }

    @Override
    public Cursor queryDocument(String documentId, String[] projection) throws FileNotFoundException {
        MatrixCursor result = new MatrixCursor(
            projection != null ? projection : DEFAULT_DOCUMENT_PROJECTION
        );
        File file = resolveDocId(documentId);
        if (!file.exists()) throw new FileNotFoundException("Not found: " + documentId);
        includeFile(result, documentId, file);
        return result;
    }

    @Override
    public Cursor queryChildDocuments(String parentDocumentId, String[] projection, String sortOrder)
            throws FileNotFoundException {
        MatrixCursor result = new MatrixCursor(
            projection != null ? projection : DEFAULT_DOCUMENT_PROJECTION
        );
        File parent = resolveDocId(parentDocumentId);
        File[] children = parent.listFiles();
        if (children != null) {
            for (File child : children) {
                includeFile(result, docIdForChild(parentDocumentId, child.getName()), child);
            }
        }
        return result;
    }

    @Override
    public ParcelFileDescriptor openDocument(String documentId, String mode, CancellationSignal signal)
            throws FileNotFoundException {
        File file = resolveDocId(documentId);
        int accessMode = ParcelFileDescriptor.parseMode(mode);
        return ParcelFileDescriptor.open(file, accessMode);
    }

    @Override
    public String createDocument(String parentDocumentId, String mimeType, String displayName)
            throws FileNotFoundException {
        File parent = resolveDocId(parentDocumentId);
        String cleanName = displayName != null ? displayName.trim() : "untitled";
        if (cleanName.isEmpty() || cleanName.contains("/")) {
            throw new FileNotFoundException("Invalid name");
        }
        File target = new File(parent, cleanName);
        if (target.exists()) {
            int i = 1;
            while (target.exists()) {
                target = new File(parent, cleanName + " (" + i + ")");
                i++;
            }
        }
        if (Document.MIME_TYPE_DIR.equals(mimeType)) {
            if (!target.mkdirs()) throw new FileNotFoundException("Failed to create folder");
        } else {
            try {
                if (!target.createNewFile()) throw new FileNotFoundException("Failed to create file");
            } catch (IOException e) {
                throw new FileNotFoundException(e.getMessage());
            }
        }
        return docIdForFile(target);
    }

    @Override
    public String renameDocument(String documentId, String displayName) throws FileNotFoundException {
        if (ROOT_DATA_ID.equals(documentId) || ROOT_EXT_ID.equals(documentId)) {
            throw new FileNotFoundException("Cannot rename root");
        }
        File file = resolveDocId(documentId);
        File parent = file.getParentFile();
        if (parent == null || displayName == null || displayName.trim().isEmpty()) {
            throw new FileNotFoundException("Invalid rename target");
        }
        File dst = new File(parent, displayName.trim());
        if (!file.renameTo(dst)) throw new FileNotFoundException("Rename failed");
        return docIdForFile(dst);
    }

    @Override
    public void deleteDocument(String documentId) throws FileNotFoundException {
        if (ROOT_DATA_ID.equals(documentId) || ROOT_EXT_ID.equals(documentId)) {
            throw new FileNotFoundException("Cannot delete root");
        }
        File file = resolveDocId(documentId);
        if (!deleteRecursive(file)) {
            throw new FileNotFoundException("Delete failed");
        }
    }

    @Override
    public boolean isChildDocument(String parentDocumentId, String documentId) {
        try {
            File parent = resolveDocId(parentDocumentId);
            File child = resolveDocId(documentId);
            String p = parent.getCanonicalPath();
            String c = child.getCanonicalPath();
            return c.equals(p) || c.startsWith(p + File.separator);
        } catch (IOException e) {
            return false;
        }
    }

    @Override
    public String getDocumentType(String documentId) throws FileNotFoundException {
        return getMimeType(resolveDocId(documentId));
    }

    private void includeFile(MatrixCursor result, String docId, File file) {
        int flags = 0;
        if (file.isDirectory()) {
            if (file.canWrite()) flags |= Document.FLAG_DIR_SUPPORTS_CREATE;
        } else {
            if (file.canWrite()) flags |= Document.FLAG_SUPPORTS_WRITE;
        }
        if (file.getParentFile() != null && file.getParentFile().canWrite()
                && !ROOT_DATA_ID.equals(docId) && !ROOT_EXT_ID.equals(docId)) {
            flags |= Document.FLAG_SUPPORTS_DELETE | Document.FLAG_SUPPORTS_RENAME;
        }

        MatrixCursor.RowBuilder row = result.newRow();
        row.add(Document.COLUMN_DOCUMENT_ID, docId);
        row.add(Document.COLUMN_DISPLAY_NAME,
            ROOT_DATA_ID.equals(docId) ? "Data"
                : ROOT_EXT_ID.equals(docId) ? "Android/data"
                : file.getName());
        row.add(Document.COLUMN_SIZE, file.isDirectory() ? 0L : file.length());
        row.add(Document.COLUMN_MIME_TYPE, getMimeType(file));
        row.add(Document.COLUMN_LAST_MODIFIED, file.lastModified());
        row.add(Document.COLUMN_FLAGS, flags);
    }

    private String getMimeType(File file) {
        if (file.isDirectory()) return Document.MIME_TYPE_DIR;
        String name = file.getName();
        int dot = name.lastIndexOf('.');
        if (dot >= 0 && dot < name.length() - 1) {
            String ext = name.substring(dot + 1).toLowerCase(Locale.US);
            String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
            if (mime != null) return mime;
        }
        return "application/octet-stream";
    }

    private boolean deleteRecursive(File file) {
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursive(child);
                }
            }
        }
        return file.delete();
    }
}
