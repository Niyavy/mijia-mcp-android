import java.io.File;
import java.io.FileOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** 打包 APK 内容（不额外写 META-INF/MANIFEST.MF）。 */
public final class ZipPack {
    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.err.println("usage: ZipPack out.apk dirOrFile...");
            System.exit(2);
        }
        ZipOutputStream zos = new ZipOutputStream(new FileOutputStream(args[0]));
        for (int i = 1; i < args.length; i++) {
            File f = new File(args[i]);
            if (f.isDirectory()) {
                addTree(f, "", zos);
            } else {
                addFile(f, f.getName(), zos);
            }
        }
        zos.close();
    }

    private static void addTree(File dir, String prefix, ZipOutputStream zos) throws Exception {
        File[] items = dir.listFiles();
        if (items == null) {
            return;
        }
        java.util.Arrays.sort(items);
        for (File item : items) {
            String name = prefix + item.getName();
            if (item.isDirectory()) {
                addTree(item, name + "/", zos);
            } else {
                addFile(item, name, zos);
            }
        }
    }

    private static void addFile(File file, String name, ZipOutputStream zos) throws Exception {
        ZipEntry entry = new ZipEntry(name);
        entry.setTime(0L);
        zos.putNextEntry(entry);
        java.io.FileInputStream fis = new java.io.FileInputStream(file);
        byte[] buf = new byte[65536];
        int n;
        while ((n = fis.read(buf)) > 0) {
            zos.write(buf, 0, n);
        }
        fis.close();
        zos.closeEntry();
    }
}
