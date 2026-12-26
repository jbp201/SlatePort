// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.jbp201.slateport;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Arrays;
import java.util.List;
import java.util.zip.CRC32;

public final class PlanTest {
    private static int n;
    static void expect(boolean ok) { n++; if (!ok) throw new AssertionError("case "+n); }
    static void reject(String raw) {
        boolean rejected=false;
        try {Catalog.parse(raw,"MacBookAir10,1");} catch(Exception expected){rejected=true;}
        expect(rejected);
    }
    static String entry(String model,String v,String b) {
        return "<key>"+model+"</key><dict><key>Restore</key><dict><key>ProductVersion</key><string>"+v+
            "</string><key>BuildVersion</key><string>"+b+"</string><key>FirmwareURL</key>"+
            "<string>https://updates.cdn-apple.com/test/UniversalMac_"+v+"_"+b+"_Restore.ipsw</string></dict></dict>";
    }
    static long crc(byte[] value) {
        CRC32 crc = new CRC32();
        crc.update(value);
        return crc.getValue();
    }
    static void macFirmwareRecovery() throws Exception {
        Path home = Files.createTempDirectory("slate-26c91-home");
        Path firmware = Files.createDirectory(home.resolve("firmware"));
        Path staging = Files.createDirectory(home.resolve("root.new"));
        Path stagingMarker = staging.resolve("synthetic-state");
        byte[] stagingBytes = "leave staging alone".getBytes(StandardCharsets.US_ASCII);
        Files.write(stagingMarker, stagingBytes);
        String[] members = {
            "Firmware/all_flash/DeviceTree.j313ap.im4p",
            "141-78526-093.dmg",
            "141-78703-092.dmg.aea",
            "141-78788-090.dmg.aea"
        };
        byte[][] expected = {
            "tree".getBytes(StandardCharsets.US_ASCII),
            "app-os".getBytes(StandardCharsets.US_ASCII),
            "system-os".getBytes(StandardCharsets.US_ASCII),
            "os-volume".getBytes(StandardCharsets.US_ASCII)
        };
        long[] sizes = new long[expected.length], crcs = new long[expected.length];
        try {
            for (int i = 0; i < members.length; i++) {
                String name = new File(members[i]).getName();
                sizes[i] = expected[i].length;
                crcs[i] = crc(expected[i]);
                byte[] bytes = expected[i].clone();
                if (i == 2) bytes[0] ^= 1;  // Same length, wrong CRC.
                Files.write(firmware.resolve(name), bytes);
            }
            Path part = firmware.resolve("141-78703-092.dmg.aea.part");
            Path chunks = firmware.resolve("141-78703-092.dmg.aea.part.chunks");
            byte[] partial = "resumable bytes".getBytes(StandardCharsets.US_ASCII);
            byte[] progress = "0+15\n".getBytes(StandardCharsets.US_ASCII);
            Files.write(part, partial);
            Files.write(chunks, progress);

            List<String> repaired = MacFirmwareRecovery.removeCorrupt(firmware.toFile(), members,
                    sizes, crcs, MacFirmwareRecovery::crc);
            expect(repaired.size() == 1 && repaired.get(0).contains("141-78703-092.dmg.aea")
                    && repaired.get(0).contains("CRC32 mismatch"));
            expect(Files.notExists(firmware.resolve("141-78703-092.dmg.aea"), LinkOption.NOFOLLOW_LINKS));
            for (int i : new int[] {0, 1, 3}) {
                expect(Arrays.equals(Files.readAllBytes(firmware.resolve(new File(members[i]).getName())), expected[i]));
            }
            expect(Arrays.equals(Files.readAllBytes(part), partial)
                    && Arrays.equals(Files.readAllBytes(chunks), progress));
            expect(Arrays.equals(Files.readAllBytes(stagingMarker), stagingBytes));

            Files.write(firmware.resolve("141-78703-092.dmg.aea"), expected[2]);
            expect(MacFirmwareRecovery.removeCorrupt(firmware.toFile(), members, sizes, crcs,
                    MacFirmwareRecovery::crc).isEmpty());

            Path tree = firmware.resolve("DeviceTree.j313ap.im4p");
            Files.write(tree, new byte[] {1});
            List<String> shortFile = MacFirmwareRecovery.removeCorrupt(firmware.toFile(), members,
                    sizes, crcs, MacFirmwareRecovery::crc);
            expect(shortFile.size() == 1 && shortFile.get(0).contains("size 1/4")
                    && Files.notExists(tree, LinkOption.NOFOLLOW_LINKS));
            expect(Arrays.equals(Files.readAllBytes(firmware.resolve("141-78526-093.dmg")), expected[1])
                    && Arrays.equals(Files.readAllBytes(firmware.resolve("141-78703-092.dmg.aea")), expected[2])
                    && Arrays.equals(Files.readAllBytes(firmware.resolve("141-78788-090.dmg.aea")), expected[3]));
            Files.write(tree, expected[0]);

            Files.write(firmware.resolve("DeviceTree.j313ap.im4p"), new byte[] {1});
            Path conflict = firmware.resolve("141-78788-090.dmg.aea");
            Files.delete(conflict);
            Files.createDirectory(conflict);
            boolean rejected = false;
            try {
                MacFirmwareRecovery.removeCorrupt(firmware.toFile(), members, sizes, crcs,
                        MacFirmwareRecovery::crc);
            } catch (IOException expectedFailure) {
                rejected = expectedFailure.getMessage().contains("left untouched")
                        && expectedFailure.getMessage().contains(conflict.getFileName().toString());
            }
            expect(rejected && Files.size(firmware.resolve("DeviceTree.j313ap.im4p")) == 1
                    && Files.isDirectory(conflict, LinkOption.NOFOLLOW_LINKS));
        } finally {
            try (java.util.stream.Stream<Path> all = Files.walk(home)) {
                for (Path path : all.sorted(java.util.Comparator.reverseOrder()).toArray(Path[]::new))
                    Files.deleteIfExists(path);
            }
        }
    }
    public static void main(String[] args) throws Exception {
        PollGate polls = new PollGate();
        expect(polls.schedule());
        expect(!polls.schedule()); // repeated resume must not add another poll chain
        polls.fired();
        expect(polls.schedule()); // a completed poll can schedule its successor
        polls.cancel();
        expect(polls.schedule()); // pause cancels the queued callback for a later resume
        polls.fired();
        long g=Plan.GIB;
        expect(Plan.remaining(128*g,3*g,96)==93*g);
        expect(Plan.remaining(72*g,0,96)==64*g);
        expect(Plan.remaining(6*g,0,96)==0);
        expect(Plan.remaining(256*g,128*g,80)==0);
        expect(Plan.remaining(256*g,-1,80)==0);
        expect(Plan.remaining(256*g,0,0)==0);
        expect(Plan.MIN==16 && Plan.MAX==1024 && Plan.STEP==4 && (Plan.MAX-Plan.MIN)%Plan.STEP==0);
        expect(Plan.remaining(1024*g,100*g,Plan.MAX)==924*g);
        expect(Plan.remaining(1024*g,100*g,Plan.MIN)==0);
        expect(Plan.remaining(1024*g,0,Plan.MIN)==16*g);
        expect(Plan.remaining(1024*g,0,Plan.MAX+1)==0);
        macFirmwareRecovery();
        expect(Plan.required(65*g,14*g,9*g)==56*g);
        expect(Plan.required(65*g,14*g,20*g)==51*g);
        expect(!Plan.auto(true,false,false,false,70*g,65*g));
        expect(!Plan.auto(true,true,false,false,60*g,65*g));
        expect(!Plan.auto(true,true,true,false,70*g,65*g));
        expect(!Plan.auto(true,true,false,true,70*g,65*g));
        expect(Plan.auto(true,true,false,false,65*g,65*g));
        expect(Plan.resolution(1920,0,false,55,false)==1920);
        expect(Plan.resolution(1920,0,false,9,false)==1280);
        expect(Plan.resolution(1920,0,false,10,true)==1920);
        expect(Plan.resolution(1920,2,false,55,true)==1600);
        expect(Plan.resolution(1920,3,false,55,true)==1280);
        expect(Plan.resolution(1920,0,true,55,false)==1600);
        expect(Plan.WIDTHS[0]==Plan.NATIVE_WIDTH && Plan.NATIVE_WIDTH==3840);
        expect(Plan.indexOfWidth(3840)==0 && Plan.indexOfWidth(2880)==3 && Plan.indexOfWidth(1920)==6
                && Plan.indexOfWidth(1280)==Plan.WIDTHS.length-1 && Plan.indexOfWidth(9999)<0 && Plan.indexOfWidth(0)<0);
        for (int i=1; i<Plan.WIDTHS.length; i++) expect(Plan.WIDTHS[i-1]>Plan.WIDTHS[i]);
        // Y900 13 (3840x2560, 3:2) desktop geometry for every offered width.
        int[][] y900={{3840,3840,2560},{3360,3360,2240},{3200,3200,2134},{2880,2880,1920},
            {2560,2560,1706},{2400,2400,1600},{1920,1920,1280},{1600,1600,1066},
            {1440,1440,960},{1280,1280,854}};
        for (int[] row:y900) {
            int[] geom=Plan.localGeometry(row[0],3840,2560);
            expect(geom[0]==row[1] && geom[1]==row[2] && (geom[0]&1)==0 && (geom[1]&1)==0);
        }
        // A reduced Android display mode still yields the exact native even geometry.
        expect(Plan.localGeometry(3840,2560,1706)[0]==3840 && Plan.localGeometry(3840,2560,1706)[1]==2560);
        expect(Plan.localGeometry(3840,1920,1280)[1]==2560);
        // Existing iDroid geometry expectations remain unchanged for caps up to 2560.
        expect(Plan.localGeometry(0,1800,2880)[0]==2560 && Plan.localGeometry(0,1800,2880)[1]==1600);
        expect(Plan.localGeometry(1920,1800,2880)[0]==1920 && Plan.localGeometry(1920,1800,2880)[1]==1200);
        expect(Plan.localGeometry(1600,1800,2880)[1]==1000);
        expect(Plan.localGeometry(1600,1080,2400)[0]==1600 && Plan.localGeometry(1600,1080,2400)[1]==720);
        expect(Plan.localGeometry(0,800,600)[0]==1920 && Plan.localGeometry(0,800,600)[1]==1080);
        expect(Plan.version("27.10")>Plan.version("27.3.1"));
        expect(Plan.version("27.2b")<0);
        String root="<plist><dict><key>MobileDeviceSoftwareVersionsByVersion</key><dict>";
        String end="</dict></dict></plist>";
        String mac="MacBookAir10,1";
        String raw=root+entry("Mac17,5","32.1","31G1")+entry(mac,"27.3","26C62")+
            entry(mac,"27.2.1","26B131")+end;
        Catalog c=Catalog.parse(raw,mac);
        expect(c.matches("27.3","26C62"));
        expect(!c.matches("27.3","26C61"));
        reject(raw.replace("https://","http://"));
        reject(raw.replace("updates.cdn-apple.com","updates.cdn-apple.com.example.com"));
        reject(raw.replace("updates.cdn-apple.com","evil.example@updates.cdn-apple.com"));
        reject(raw.replace(mac,"another"));
        reject(raw.replace("/test/","/../"));
        reject(raw.replace("_Restore.ipsw","_Extra_Restore.ipsw"));
        reject("<!DOCTYPE plist [<!ENTITY x 'test'>]>"+raw);
        expect(PenButtons.mask(false,0,false)==0);
        expect(PenButtons.mask(true,0,false)==1);
        expect(PenButtons.mask(true,32,false)==2);
        expect(PenButtons.mask(true,64,false)==4);
        expect(PenButtons.mask(true,32,true)==0);
        Path staging=Files.createTempDirectory("slate-test");
        try {
            expect(!MacDefaults.seed(staging.toFile()));
            Path dir=Files.createDirectories(staging.resolve("Users/darwin/Library/Preferences"));
            expect(MacDefaults.seed(staging.toFile()));
            Path p=dir.resolve(".GlobalPreferences.plist");
            String seed=new String(Files.readAllBytes(p),StandardCharsets.UTF_8);
            expect(seed.contains("zh-Hans-CN") && seed.contains("zh_CN"));
            Files.write(p,"existing settings".getBytes(StandardCharsets.UTF_8));
            expect(!MacDefaults.seed(staging.toFile()));
            expect("existing settings".equals(new String(Files.readAllBytes(p),StandardCharsets.UTF_8)));
        } finally {
            try (java.util.stream.Stream<Path> all=Files.walk(staging)) {
                for (Path f:all.sorted(java.util.Comparator.reverseOrder()).toArray(Path[]::new))
                    Files.deleteIfExists(f);
            }
        }
        if(args.length>0) {
            Catalog apple=Catalog.parse(new String(Files.readAllBytes(Paths.get(args[0])),StandardCharsets.UTF_8),mac);
            System.out.println("Apple retail catalog: "+apple.version+" ("+apple.build+")");
        }
        System.out.println(n+" cases passed");
    }
}
