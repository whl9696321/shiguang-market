package com.shiguang;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 极简正则路由：支持 /api/products/{id} 这样的路径参数。 */
public final class Router {
    @FunctionalInterface
    public interface Handler {
        void handle(Req req, Res res) throws Exception;
    }

    private static final class Route {
        final String method;
        final Pattern pattern;
        final List<String> names;
        final Handler handler;

        Route(String method, Pattern pattern, List<String> names, Handler handler) {
            this.method = method;
            this.pattern = pattern;
            this.names = names;
            this.handler = handler;
        }
    }

    private final List<Route> routes = new ArrayList<>();

    public void get(String template, Handler handler) { add("GET", template, handler); }
    public void post(String template, Handler handler) { add("POST", template, handler); }
    public void put(String template, Handler handler) { add("PUT", template, handler); }
    public void patch(String template, Handler handler) { add("PATCH", template, handler); }
    public void delete(String template, Handler handler) { add("DELETE", template, handler); }

    private void add(String method, String template, Handler handler) {
        List<String> names = new ArrayList<>();
        StringBuilder regex = new StringBuilder("^");
        Matcher m = Pattern.compile("\\{([^/}]+)}").matcher(template);
        int last = 0;
        while (m.find()) {
            regex.append(Pattern.quote(template.substring(last, m.start())));
            names.add(m.group(1));
            regex.append("([^/]+)");
            last = m.end();
        }
        regex.append(Pattern.quote(template.substring(last))).append("$");
        routes.add(new Route(method, Pattern.compile(regex.toString()), names, handler));
    }

    public boolean dispatch(Req req, Res res) throws Exception {
        for (Route r : routes) {
            if (!r.method.equals(req.method)) continue;
            Matcher m = r.pattern.matcher(req.path);
            if (!m.matches()) continue;
            for (int i = 0; i < r.names.size(); i++) {
                req.params.put(r.names.get(i), Req.urlDecode(m.group(i + 1)));
            }
            r.handler.handle(req, res);
            return true;
        }
        return false;
    }
}