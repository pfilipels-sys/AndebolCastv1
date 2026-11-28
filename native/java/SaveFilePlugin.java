package com.filipepimentel.andebolcast;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Base64;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Guarda ficheiros no telemóvel, recebidos por partes.
 * Android 10 ou superior: vídeos em Filmes/AndebolCast (aparecem na galeria), o resto em Transferências/AndebolCast.
 * Versões anteriores: pasta da própria aplicação.
 */
@CapacitorPlugin(name = "SaveFile")
public class SaveFilePlugin extends Plugin {

    private static class Target {
        OutputStream out;
        Uri uri;
        File file;
        String location;
    }

    private final Map<String, Target> open = new HashMap<>();

    @PluginMethod
    public void begin(PluginCall call) {
        String name = call.getString("name");
        String mime = call.getString("mime", "application/octet-stream");
        if (name == null || name.isEmpty()) {
            call.reject("Falta o nome do ficheiro");
            return;
        }
        name = name.replaceAll("[\\\\/:*?\"<>|]", "");
        boolean video = mime.startsWith("video/");
        Target target = new Target();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                String folder = (video ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_DOWNLOADS) + "/AndebolCast";
                ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                values.put(MediaStore.MediaColumns.RELATIVE_PATH, folder);
                values.put(MediaStore.MediaColumns.IS_PENDING, 1);
                Uri collection = video
                    ? MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                    : MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY);
                ContentResolver resolver = getContext().getContentResolver();
                target.uri = resolver.insert(collection, values);
                if (target.uri == null) throw new IOException("O Android não criou o ficheiro");
                target.out = resolver.openOutputStream(target.uri);
                target.location = (video ? "Filmes" : "Transferências") + "/AndebolCast/" + name;
            } else {
                File dir = getContext().getExternalFilesDir(video ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_DOWNLOADS);
                if (dir == null) throw new IOException("Sem armazenamento disponível");
                target.file = new File(dir, name);
                target.out = new FileOutputStream(target.file);
                target.location = target.file.getAbsolutePath();
            }
            if (target.out == null) throw new IOException("Não foi possível escrever o ficheiro");
        } catch (Exception e) {
            discard(target);
            call.reject("Não foi possível criar o ficheiro: " + e.getMessage());
            return;
        }
        String id = UUID.randomUUID().toString();
        open.put(id, target);
        JSObject result = new JSObject();
        result.put("id", id);
        call.resolve(result);
    }

    @PluginMethod
    public void append(PluginCall call) {
        Target target = open.get(call.getString("id", ""));
        String data = call.getString("data");
        if (target == null || data == null) {
            call.reject("Ficheiro desconhecido");
            return;
        }
        try {
            target.out.write(Base64.decode(data, Base64.DEFAULT));
            call.resolve();
        } catch (Exception e) {
            call.reject("Erro ao escrever: " + e.getMessage());
        }
    }

    @PluginMethod
    public void finish(PluginCall call) {
        Target target = open.remove(call.getString("id", ""));
        if (target == null) {
            call.reject("Ficheiro desconhecido");
            return;
        }
        try {
            target.out.close();
            if (target.uri != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.IS_PENDING, 0);
                getContext().getContentResolver().update(target.uri, values, null, null);
            }
        } catch (Exception e) {
            discard(target);
            call.reject("Erro ao terminar o ficheiro: " + e.getMessage());
            return;
        }
        JSObject result = new JSObject();
        result.put("location", target.location);
        call.resolve(result);
    }

    @PluginMethod
    public void cancel(PluginCall call) {
        Target target = open.remove(call.getString("id", ""));
        if (target != null) discard(target);
        call.resolve();
    }

    // Apaga um ficheiro incompleto
    private void discard(Target target) {
        try {
            if (target.out != null) target.out.close();
        } catch (IOException ignored) {}
        if (target.uri != null) getContext().getContentResolver().delete(target.uri, null, null);
        if (target.file != null) target.file.delete();
    }
}
