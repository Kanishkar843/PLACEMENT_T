package track;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;

@SpringBootApplication
public class Shortlist extends OncePerRequestFilter {
    public static void main(String[] args) { SpringApplication.run(Shortlist.class,args); }

    protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain)
            throws IOException,ServletException {
        res.setHeader("Content-Security-Policy","default-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'self'");
        res.setHeader("X-Content-Type-Options","nosniff");
        res.setHeader("Cache-Control","no-store");
        // This header requires a preflight for cross-origin scripts. CORS is disabled.
        if (!req.getMethod().equals("GET") && !"1".equals(req.getHeader("X-Shortlist"))) {
            res.sendError(403);
            return;
        }
        chain.doFilter(req,res);
    }
}
