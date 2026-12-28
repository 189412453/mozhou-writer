package cn.mozhou.writer;

/** Only per-package power controls; callers retain ownership of added exemptions. */
public final class RootPowerScript {
    public static String build(String pkg,boolean enable){
        if(pkg==null||!pkg.matches("[A-Za-z0-9_.]+"))throw new IllegalArgumentException("无效包名");
        String script="if [ \"$(id -u)\" != 0 ]; then exit 20; fi\n";
        if(enable)return script+"if cmd deviceidle whitelist 2>/dev/null | grep -F ',"+pkg+",' >/dev/null; then echo EXISTING; else cmd deviceidle whitelist +"+pkg+" >/dev/null 2>&1 || exit 21; echo ADDED; fi\n"+
            "active=1\nam set-inactive "+pkg+" false >/dev/null 2>&1 || active=0\nam set-standby-bucket "+pkg+" active >/dev/null 2>&1 || active=0\n"+
            "cmd deviceidle whitelist 2>/dev/null | grep -F ',"+pkg+",' >/dev/null || exit 22\necho ROOT_OK\nif [ \"$active\" = 1 ]; then echo ACTIVE_OK; fi\n";
        return script+"cmd deviceidle whitelist -"+pkg+" >/dev/null 2>&1 || exit 23\necho REMOVED\n";
    }
    private RootPowerScript(){}
}
