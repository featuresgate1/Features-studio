package com.features.courseramanager;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;

public final class StorageOps {
    private StorageOps() {}

    public static boolean deleteCourse(Context context,String treeUriText,String slug) {
        try {
            Uri treeUri = Uri.parse(treeUriText);
            Uri root = DocumentsContract.buildDocumentUriUsingTree(
                    treeUri,
                    DocumentsContract.getTreeDocumentId(treeUri)
            );

            Uri manager = findChild(context,treeUri,root,"Course Manager",true);
            if (manager == null) return false;

            Uri course = findChild(context,treeUri,manager,slug,true);
            if (course == null) return false;

            return DocumentsContract.deleteDocument(
                    context.getContentResolver(),
                    course
            );
        } catch (Exception e) {
            return false;
        }
    }

    private static Uri findChild(
            Context context,
            Uri treeUri,
            Uri parent,
            String name,
            boolean directory
    ) {
        String parentId = DocumentsContract.getDocumentId(parent);
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri,parentId);

        String[] projection = {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
        };

        ContentResolver resolver = context.getContentResolver();

        try (Cursor cursor = resolver.query(children,projection,null,null,null)) {
            if (cursor == null) return null;

            while (cursor.moveToNext()) {
                String id = cursor.getString(0);
                String display = cursor.getString(1);
                String mime = cursor.getString(2);
                boolean isDir = DocumentsContract.Document.MIME_TYPE_DIR.equals(mime);

                if (name.equals(display) && isDir == directory) {
                    return DocumentsContract.buildDocumentUriUsingTree(treeUri,id);
                }
            }
        } catch (Exception ignored) {
        }

        return null;
    }
}
