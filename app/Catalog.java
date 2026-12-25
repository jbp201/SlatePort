// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.jbp201.slateport;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import javax.net.ssl.HttpsURLConnection;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.*;
import org.xml.sax.helpers.DefaultHandler;

/** Read Apple's public Mac restore plist. Catalog values cannot change runtime inputs. */
final class Catalog {
    static final String FEED =
        "https://mesu.apple.com/assets/macos/com_apple_macOSIPSW/com_apple_macOSIPSW.xml";
    final String version, build, address;
    Catalog(String version, String build, String address) {
        this.version=version; this.build=build; this.address=address;
    }
    boolean matches(String v, String b) { return v.equals(version) && b.equals(build); }
    static Catalog check(String model) throws Exception {
        HttpsURLConnection c=(HttpsURLConnection)new URL(FEED).openConnection();
        c.setConnectTimeout(9000); c.setReadTimeout(10000);
        c.setInstanceFollowRedirects(false);
        try {
            if (c.getResponseCode()!=200) throw new IOException("No catalog");
            try (InputStream in=c.getInputStream(); ByteArrayOutputStream out=new ByteArrayOutputStream()) {
                byte[] b=new byte[8192]; int n;
                while ((n=in.read(b))!=-1) {
                    if (out.size()+n>4*1024*1024) throw new IOException("Catalog too large");
                    out.write(b,0,n);
                }
                return parse(new String(out.toByteArray(),StandardCharsets.UTF_8),model);
            }
        } finally { c.disconnect(); }
    }

    private static boolean valid(String v,String b,String value) {
        if (Plan.version(v)<=0 || b==null || !b.matches("[0-9]{1,3}[A-Z][0-9]{1,6}") || value==null) return false;
        try {
            URI u=new URI(value);
            return "https".equals(u.getScheme()) && "updates.cdn-apple.com".equals(u.getRawAuthority())
                && u.getRawQuery()==null && u.getRawFragment()==null
                && u.getRawPath().matches("/[A-Za-z0-9_./-]+") && !u.getRawPath().contains("..")
                && u.getRawPath().endsWith("/UniversalMac_"+v+"_"+b+"_Restore.ipsw");
        } catch (URISyntaxException bad) { return false; }
    }
    static Catalog parse(String raw, String model) throws Exception {
        if (raw.contains("<!ENTITY") || raw.contains("[<!")) throw new IOException("Invalid plist");
        class Items extends DefaultHandler {
            final ArrayDeque<String> stack=new ArrayDeque<>();
            final StringBuilder text=new StringBuilder();
            String key="", version, build, url;
            Catalog newest;
            @Override public InputSource resolveEntity(String pub,String sys) {
                return new InputSource(new StringReader(""));
            }
            @Override public void startElement(String uri,String name,String tag,Attributes attrs) throws SAXException {
                text.setLength(0);
                if ("dict".equals(tag)) {
                    if (stack.size()>=32) throw new SAXException("Nested plist");
                    stack.push(key);
                    if ("Restore".equals(key)) { version=null; build=null; url=null; }
                    key="";
                }
            }
            @Override public void characters(char[] chars,int start,int n) { text.append(chars,start,n); }
            @Override public void endElement(String uri,String name,String tag) {
                String val=text.toString().trim();
                if ("key".equals(tag)) key=val;
                if ("string".equals(tag) && "Restore".equals(stack.peek())) {
                    if ("ProductVersion".equals(key)) version=val;
                    if ("BuildVersion".equals(key)) build=val;
                    if ("FirmwareURL".equals(key)) url=val;
                }
                if ("dict".equals(tag)) {
                    if ("Restore".equals(stack.peek()) && stack.contains(model) &&
                            stack.contains("MobileDeviceSoftwareVersionsByVersion") &&
                            valid(version,build,url) &&
                            (newest==null || Plan.version(version)>Plan.version(newest.version)))
                        newest=new Catalog(version,build,url);
                    stack.pop(); key="";
                }
                text.setLength(0);
            }
        }
        Items items=new Items();
        SAXParserFactory.newInstance().newSAXParser().parse(new InputSource(new StringReader(raw)),items);
        if (items.newest==null) throw new IOException("No retail build for this model");
        return items.newest;
    }
}
