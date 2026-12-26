// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.jbp201.slateport;

import java.util.HashMap;
import java.util.Map;

public final class MacDisplayProfileTest {
    private static final class MemoryStore implements MacDisplayProfile.Store {
        final Map<String, String> values = new HashMap<>();
        public String getString(String key, String fallback) {
            String value=values.get(key);
            return value==null?fallback:value;
        }
        public void putString(String key,String value) { values.put(key,value); }
        public void putSelection(String key,String value,String migrationKey) {
            values.put(key,value);
            values.put(migrationKey,Boolean.toString(true));
        }
        Map<String,String> snapshot() { return new HashMap<>(values); }
    }

    private static int cases;
    private static void expect(boolean value) {
        cases++;
        if (!value) throw new AssertionError("case " + cases);
    }

    public static void main(String[] args) {
        expect("mac_local_max_width".equals(MacDisplayProfile.capKey()));
        expect("mac_display_profile_migrated".equals(MacDisplayProfile.migratedKey()));
        expect("resolution".equals(MacDisplayProfile.legacyKey("resolution")));
        expect("mac_local_max_width.custom".equals(MacDisplayProfile.customKey()));

        expect("AUTO".equals(MacDisplayProfile.migrateCap(true,0,false,0,"W1920")));
        expect("W1920".equals(MacDisplayProfile.migrateCap(true,1920,false,0,"W1600")));
        expect("W1600".equals(MacDisplayProfile.migrateCap(false,0,true,2,"W1920")));
        expect("W2400".equals(MacDisplayProfile.migrateCap(false,0,false,0,"W2400")));
        expect("AUTO".equals(MacDisplayProfile.migrateCap(false,0,false,0,null)));
        expect("AUTO".equals(MacDisplayProfile.migrateCap(true,9999,false,0,"W1600")));
        expect(MacDisplayProfile.validCap("AUTO") && MacDisplayProfile.validCap("W3840"));
        expect(!MacDisplayProfile.validCap("W2000") && !MacDisplayProfile.validCap("W-1"));
        expect(MacDisplayProfile.width("AUTO")==0 && MacDisplayProfile.width("W1600")==1600);
        expect("AUTO".equals(MacDisplayProfile.capForWidth(0)));
        expect("W1440".equals(MacDisplayProfile.capForWidth(1440)));
        expect(MacDisplayProfile.capForWidth(2000)==null);

        MemoryStore store=new MemoryStore();
        expect(MacDisplayProfile.saveSelection(store,"W1920",true));
        expect("W1920".equals(MacDisplayProfile.selectedCap(store)));
        expect("true".equals(store.values.get(MacDisplayProfile.migratedKey())));
        expect(store.values.containsKey("mac_local_max_width"));
        expect(store.values.size()==2);
        Map<String,String> beforeCanceledSelection=store.snapshot();
        expect(!MacDisplayProfile.saveSelection(store,"W1600",false));
        expect(beforeCanceledSelection.equals(store.snapshot()));
        expect(MacDisplayProfile.saveCustom(store,"W1920",true));
        expect("W1920".equals(MacDisplayProfile.customCap(store)));
        expect(MacDisplayProfile.saveSelection(store,"W1600",true));
        Map<String,String> beforeCancel=new HashMap<>(store.snapshot());
        expect(!MacDisplayProfile.saveCustom(store,"W1600",false));
        expect(!MacDisplayProfile.restoreCustom(store,false));
        expect(beforeCancel.equals(store.snapshot()));
        expect(MacDisplayProfile.restoreCustom(store,true));
        expect("W1920".equals(MacDisplayProfile.selectedCap(store)));
        expect(!MacDisplayProfile.saveCustom(store,"W2000",true));
        expect("W1920".equals(MacDisplayProfile.customCap(store)));

        System.out.println(cases+" Mac display profile cases passed");
    }
}
