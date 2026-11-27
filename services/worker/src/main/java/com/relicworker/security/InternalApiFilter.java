package com.relicworker.security;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;

/** Không tin userId từ trình duyệt: worker không public, mọi API nghiệp vụ cần token của Core. */
@Component
public class InternalApiFilter extends OncePerRequestFilter {
    private final ServiceToken token;
    public InternalApiFilter(ServiceToken token) { this.token=token; }
    @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain) throws IOException,ServletException {
        if (!("GET".equals(request.getMethod()) && "/health".equals(request.getRequestURI())) &&
                !token.accepts(request.getHeader(ServiceToken.HEADER))) {
            response.sendError(401); return;
        }
        chain.doFilter(request,response);
    }
}
