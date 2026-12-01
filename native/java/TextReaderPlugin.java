package com.filipepimentel.andebolcast;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Point;
import android.util.Base64;
import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

/**
 * Lê o texto de uma imagem no próprio telemóvel (ML Kit, sem internet).
 * Devolve cada palavra com os quatro cantos, para a página reconstruir as linhas.
 */
@CapacitorPlugin(name = "TextReader")
public class TextReaderPlugin extends Plugin {

    @PluginMethod
    public void read(PluginCall call) {
        String data = call.getString("image");
        if (data == null) {
            call.reject("Falta a imagem");
            return;
        }
        final Bitmap bitmap;
        try {
            byte[] bytes = Base64.decode(data, Base64.DEFAULT);
            bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        } catch (Exception | OutOfMemoryError e) {
            call.reject("Não foi possível abrir a imagem");
            return;
        }
        if (bitmap == null) {
            call.reject("Não foi possível abrir a imagem");
            return;
        }
        TextRecognizer recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener(text -> {
                JSArray words = new JSArray();
                for (Text.TextBlock block : text.getTextBlocks()) {
                    for (Text.Line line : block.getLines()) {
                        for (Text.Element element : line.getElements()) {
                            Point[] corners = element.getCornerPoints();
                            if (corners == null || corners.length < 4) continue;
                            JSArray points = new JSArray();
                            for (Point corner : corners) {
                                points.put(corner.x);
                                points.put(corner.y);
                            }
                            JSObject word = new JSObject();
                            word.put("text", element.getText());
                            word.put("points", points);
                            words.put(word);
                        }
                    }
                }
                JSObject result = new JSObject();
                result.put("words", words);
                call.resolve(result);
            })
            .addOnFailureListener(e -> call.reject("Não foi possível ler o texto: " + e.getMessage()))
            .addOnCompleteListener(task -> {
                recognizer.close();
                bitmap.recycle();
            });
    }
}
