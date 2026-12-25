// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.jbp201.slateport;

import java.nio.file.*;
import java.nio.charset.StandardCharsets;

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
    public static void main(String[] args) throws Exception {
        long g=Plan.GIB;
        expect(Plan.remaining(128*g,3*g,96)==93*g);
        expect(Plan.remaining(72*g,0,96)==64*g);
        expect(Plan.remaining(6*g,0,96)==0);
        expect(Plan.remaining(256*g,128*g,80)==0);
        expect(Plan.remaining(256*g,-1,80)==0);
        expect(Plan.remaining(256*g,0,0)==0);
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
