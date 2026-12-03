package in.tjm;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.stereotype.Component;
import org.springframework.http.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.cors.*;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.server.ResponseStatusException;
import javax.crypto.SecretKey;
import java.io.IOException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;

@Component class JwtService {
  private final SecretKey key; private final long hrs;
  JwtService(@Value("${jwt.secret}") String s,@Value("${jwt.expiry-hours}") long h){ key=Keys.hmacShaKeyFor(s.getBytes()); hrs=h; }
  String make(User u){ return Jwts.builder().subject(u.getId()).claim("role",u.getRole()).issuedAt(new Date()).expiration(new Date(System.currentTimeMillis()+hrs*3600_000)).signWith(key).compact(); }
  io.jsonwebtoken.Claims parse(String t){ return Jwts.parser().verifyWith(key).build().parseSignedClaims(t).getPayload(); }
}
@Component class JwtFilter extends OncePerRequestFilter {
  private final JwtService jwt; JwtFilter(JwtService j){jwt=j;}
  protected void doFilterInternal(HttpServletRequest q,HttpServletResponse r,FilterChain c) throws ServletException,IOException {
    String h=q.getHeader("Authorization");
    if(h!=null&&h.startsWith("Bearer ")){ try{ var cl=jwt.parse(h.substring(7)); // role comes from the signed token, never the client
      SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(cl.getSubject(),null,List.of(new SimpleGrantedAuthority("ROLE_"+cl.get("role"))))); }catch(Exception ignored){} }
    c.doFilter(q,r);
  }
}
@Configuration @EnableMethodSecurity class SecurityConfig {
  @Bean PasswordEncoder enc(){ return new BCryptPasswordEncoder(); }
  @Bean SecurityFilterChain chain(HttpSecurity h,JwtFilter f,@Value("${app.cors-origin}") String origin) throws Exception {
    return h.csrf(c->c.disable()).sessionManagement(s->s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
      .cors(c->c.configurationSource(req->{ var cc=new CorsConfiguration(); cc.setAllowedOrigins(List.of(origin)); cc.setAllowedMethods(List.of("*")); cc.setAllowedHeaders(List.of("*")); return cc; }))
      .authorizeHttpRequests(a->a.requestMatchers("/api/auth/signup","/api/auth/login","/api/locations","/api/districts","/api/categories","/api/stats","/api/categories/counts").permitAll()
        .requestMatchers(HttpMethod.GET,"/api/jobs","/api/jobs/nearby","/api/jobs/category/*").permitAll()
        .requestMatchers(HttpMethod.GET,"/api/jobs/mine").authenticated().requestMatchers(HttpMethod.GET,"/api/jobs/*").permitAll()
        .anyRequest().authenticated())
      .exceptionHandling(e->e.authenticationEntryPoint((q,r,x)->ApiErrorWriter.write(r,401,"UNAUTHORIZED","Please log in to continue."))
        .accessDeniedHandler((q,r,x)->ApiErrorWriter.write(r,403,"FORBIDDEN","You do not have permission to perform this action.")))
      .addFilterBefore(f,UsernamePasswordAuthenticationFilter.class).build();
  }
}
@RestController @RequestMapping("/api") class AuthController {
  private final UserRepository users; private final PasswordEncoder enc; private final JwtService jwt;
  AuthController(UserRepository u,PasswordEncoder e,JwtService j){users=u;enc=e;jwt=j;}
  record Signup(String name,String mobile,String email,String password){}
  record Login(String identifier,String password){}
  private static String normalizeEmail(String email){
    if(email==null||!email.matches("(?i)^[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}$")) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Enter a valid email address");
    return email.trim().toLowerCase(Locale.ROOT);
  }
  @PostMapping("/auth/signup") Map<String,Object> signup(@RequestBody Signup s){
    String email=normalizeEmail(s.email());
    if(s.name()==null||s.name().isBlank()||s.mobile()==null||!s.mobile().matches("\\d{10}")||s.password()==null||s.password().length()<8) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Valid name, 10-digit mobile and 8+ char password required");
    if(users.findByMobile(s.mobile()).isPresent()) throw new ResponseStatusException(HttpStatus.CONFLICT,"Mobile already registered");
    if(users.findByEmailIgnoreCase(email).isPresent()) throw new ResponseStatusException(HttpStatus.CONFLICT,"Email already registered");
    User u=new User(); u.setName(s.name().trim()); u.setMobile(s.mobile()); u.setEmail(email); u.setRole("USER"); u.setPassword(enc.encode(s.password()));
    users.save(u); return Map.of("token",jwt.make(u),"user",u);
  }
  private static final Map<String,List<Long>> FAILS=new java.util.concurrent.ConcurrentHashMap<>();
  @PostMapping("/auth/login") Map<String,Object> login(@RequestBody Login l){
    long now=System.currentTimeMillis(); if(FAILS.getOrDefault(String.valueOf(l.identifier()),List.of()).stream().filter(t->now-t<900_000).count()>=5) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Too many failed attempts. Try again in 15 minutes.");
    User u=users.findByMobile(l.identifier()).or(()->users.findByEmailIgnoreCase(l.identifier())).orElseThrow(()->new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid credentials"));
    if(!enc.matches(l.password(),u.getPassword())){ FAILS.computeIfAbsent(l.identifier(),k->new java.util.concurrent.CopyOnWriteArrayList<>()).add(now); throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid credentials"); }
    return Map.of("token",jwt.make(u),"user",u);
  }
  @GetMapping("/auth/me") User me(org.springframework.security.core.Authentication a){ return users.findById(a.getName()).orElseThrow(); }
  @GetMapping("/locations") Map<String,List<String>> locations(){ return Locations.all(); }
  @GetMapping("/districts") List<String> districts(){ return Locations.all().values().stream().flatMap(List::stream).toList(); }
  @GetMapping("/categories") List<String> categories(){ return List.of("Daily Labour","House Workers","Electricians","Plumbers","Hotel and Restaurant Staff","Sales and Shop Staff","Beauticians","Tuition Teachers","Drivers","Information Technology","Other Services"); }
}
