package track;

import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.*;
import com.nimbusds.jwt.*;
import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.security.*;
import java.text.ParseException;
import java.time.Instant;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;

@RestController
@RequestMapping("/api/auth")
public class Auth {
    private final JdbcTemplate db;
    private final SecureRandom random = new SecureRandom();
    private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder(12);
    private final String dummy = bcrypt.encode(UUID.randomUUID().toString());
    private final byte[] key;

    public Auth(JdbcTemplate db) {
        this.db=db;
        String secret=System.getenv("JWT_SECRET");
        key=secret==null ? random.generateSeed(32) : Base64.getDecoder().decode(secret);
        if(key.length<32) throw new IllegalArgumentException("JWT_SECRET requires at least 32 decoded bytes");
    }

    record Credentials(@NotBlank @Email @Size(max=254) String email,
                       @NotBlank @Size(min=10,max=72) String password) {}
    record User(String id,String email,String hash) {}
    record Profile(String email) {}

    private ResponseStatusException denied() { return new ResponseStatusException(HttpStatus.UNAUTHORIZED); }
    private long now() { return Instant.now().getEpochSecond(); }

    private String cookie(HttpServletRequest req,String name) {
        if(req.getCookies()!=null)
            for(Cookie c:req.getCookies()) if(name.equals(c.getName())) return c.getValue();
        return "";
    }

    private void set(HttpServletRequest req,HttpServletResponse res,String name,String value,int ttl) {
        res.addHeader("Set-Cookie",ResponseCookie.from(name,value).path("/api").httpOnly(true)
            .sameSite("Strict").secure(req.isSecure()).maxAge(ttl).build().toString());
    }

    private String digest(String token) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(UTF_8))); }
        catch(NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    @PostMapping({"/register","/login"})
    @Transactional
    public Profile authenticate(@Valid @RequestBody Credentials input,HttpServletRequest req,HttpServletResponse res)
            throws JOSEException {
        String email=input.email().toLowerCase(Locale.ROOT);
        if(input.password().getBytes(UTF_8).length>72) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        String uid;
        if(req.getRequestURI().endsWith("/register")) {
            uid=UUID.randomUUID().toString();
            try { db.update("insert into users_app values(?,?,?)",uid,email,bcrypt.encode(input.password())); }
            catch(DuplicateKeyException e) { throw new ResponseStatusException(HttpStatus.CONFLICT); }
        } else {
            var user=db.query("select * from users_app where email=?",
                (r,i)->new User(r.getString(1),email,r.getString(3)),email).stream().findFirst();
            if(!bcrypt.matches(input.password(),user.map(User::hash).orElse(dummy)) || user.isEmpty()) throw denied();
            uid=user.get().id();
        }
        db.update("delete from sessions where expires<=? or digest=?",now(),digest(cookie(req,"refresh")));
        return issue(uid,email,req,res);
    }

    private Profile issue(String uid,String email,HttpServletRequest req,HttpServletResponse res) throws JOSEException {
        String sid=UUID.randomUUID().toString();
        byte[] bytes=new byte[32];
        random.nextBytes(bytes);
        String refresh=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        db.update("insert into sessions values(?,?,?,?)",sid,uid,digest(refresh),now()+604800);
        var claims=new JWTClaimsSet.Builder().issuer("shortlist").audience("web").subject(uid).jwtID(sid)
            .issueTime(new Date()).expirationTime(Date.from(Instant.now().plusSeconds(900))).build();
        var jwt=new SignedJWT(new JWSHeader(JWSAlgorithm.HS256),claims);
        jwt.sign(new MACSigner(key));
        set(req,res,"access",jwt.serialize(),900);
        set(req,res,"refresh",refresh,604800);
        return new Profile(email);
    }

    record Identity(String id,String email) {}
    private Identity lookup(String condition,String value) {
        return db.query("select id,email from users_app join sessions on uid=id where expires>? and "+condition,
            (r,i)->new Identity(r.getString(1),r.getString(2)),now(),value).stream().findFirst().orElseThrow(this::denied);
    }

    Identity require(HttpServletRequest req) {
        try {
            var jwt=SignedJWT.parse(cookie(req,"access"));
            if(!JWSAlgorithm.HS256.equals(jwt.getHeader().getAlgorithm()) || !jwt.verify(new MACVerifier(key))) throw denied();
            var c=jwt.getJWTClaimsSet();
            if(!"shortlist".equals(c.getIssuer()) || !c.getAudience().contains("web")
                || c.getExpirationTime()==null || !c.getExpirationTime().after(new Date())) throw denied();
            Identity user=lookup("sid=?",c.getJWTID());
            if(!user.id().equals(c.getSubject())) throw denied();
            return user;
        } catch(ParseException | JOSEException | IllegalArgumentException e) { throw denied(); }
    }

    @GetMapping("/me")
    public Profile me(HttpServletRequest req) { return new Profile(require(req).email()); }

    @PostMapping("/refresh")
    @Transactional
    public Profile refresh(HttpServletRequest req,HttpServletResponse res) throws JOSEException {
        String hash=digest(cookie(req,"refresh"));
        Identity user=lookup("digest=?",hash);
        if(db.update("delete from sessions where digest=?",hash)!=1) throw denied();
        return issue(user.id(),user.email(),req,res);
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(HttpServletRequest req,HttpServletResponse res) {
        db.update("delete from sessions where digest=?",digest(cookie(req,"refresh")));
        set(req,res,"access","",0);
        set(req,res,"refresh","",0);
    }
}
