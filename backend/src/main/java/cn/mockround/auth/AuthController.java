package cn.mockround.auth;

import cn.mockround.common.ApiException;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;

@RestController
@RequestMapping("/api")
public class AuthController {
    private final AccountMapper accounts;
    private final PasswordEncoder passwords;
    private final JwtEncoder encoder;
    private final StringRedisTemplate redis;
    private static final Duration SESSION_LIFETIME = Duration.ofHours(12);

    public AuthController(AccountMapper accounts, PasswordEncoder passwords, JwtEncoder encoder,
                          StringRedisTemplate redis) {
        this.accounts = accounts;
        this.passwords = passwords;
        this.encoder = encoder;
        this.redis = redis;
    }

    record Credentials(
            @NotNull @Pattern(regexp = "[a-zA-Z0-9_]{3,32}", message = "账号为 3 至 32 位字母、数字或下划线") String username,
            @NotBlank @Size(min = 8, max = 72, message = "密码长度为 8 至 72 位") String password,
            @Size(max = 32, message = "昵称不超过 32 字") String displayName) {}
    record Session(String token, Account.View user) {}
    record Rename(@NotBlank @Size(max = 32) String displayName) {}
    record Status(boolean enabled) {}

    @Bean
    ApplicationRunner initAdmin(@Value("${mockround.initial-admin-password}") String password) {
        return args -> {
            if (accounts.byUsername("admin") == null) {
                if (password.length() < 12) throw new IllegalStateException("Set a strong ADMIN_PASSWORD");
                create("admin", password, "题库管理员", "ADMIN");
            }
        };
    }

    @GetMapping("/health")
    Map<String, String> health() {
        accounts.selectCount(null);
        redis.hasKey("mr:health");
        return Map.of("status", "UP");
    }

    @PostMapping("/auth/register")
    Session register(@Valid @RequestBody Credentials body, HttpServletRequest request) {
        limit("signup:" + request.getRemoteAddr(), 30);
        if (accounts.byUsername(body.username()) != null) throw ApiException.conflict("该账号已被使用");
        var name = body.displayName();
        return session(create(body.username(), body.password(),
                name == null || name.isBlank() ? body.username() : name.strip(), "STUDENT"));
    }

    @PostMapping("/auth/login")
    Session login(@Valid @RequestBody Credentials body, HttpServletRequest request) {
        String key = "login:" + request.getRemoteAddr() + ":" + body.username().toLowerCase(Locale.ROOT);
        limit(key, 10);
        Account a = accounts.byUsername(body.username());
        if (a == null || body.password().getBytes(StandardCharsets.UTF_8).length > 72 || !passwords.matches(body.password(), a.passwordHash))
            throw new ApiException(HttpStatus.UNAUTHORIZED, "账号或密码错误");
        if (!a.enabled) throw new ApiException(HttpStatus.FORBIDDEN, "账号已停用，请联系管理员");
        redis.delete("mr:limit:" + key);
        return session(a);
    }

    @GetMapping("/auth/me")
    Account.View me() {
        return accounts.selectById(Current.id()).view();
    }

    @PutMapping("/auth/me")
    Account.View rename(@Valid @RequestBody Rename body) {
        Account patch = new Account();
        patch.id = Current.id();
        patch.displayName = body.displayName().strip();
        accounts.updateById(patch);
        return me();
    }

    @PostMapping("/auth/logout")
    void logout() {
        redis.delete(SecurityConfig.SESSION + Current.token().getId());
    }

    @GetMapping("/admin/accounts")
    List<Account.View> list() {
        return accounts.selectList(new QueryWrapper<Account>().orderByDesc("id"))
                .stream().map(Account::view).toList();
    }

    @PutMapping("/admin/accounts/{id}")
    void update(@PathVariable long id, @RequestBody Status status) {
        var target = accounts.selectById(id);
        if (target == null) throw ApiException.missing();
        if (!"STUDENT".equals(target.role)) throw ApiException.bad("只能管理学生账号");
        target.enabled = status.enabled();
        accounts.updateById(target);
    }

    private Account create(String username, String password, String displayName, String role) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72)
            throw ApiException.bad("密码不能超过 72 字节");
        Account a = new Account();
        a.username = username;
        a.displayName = displayName;
        a.passwordHash = passwords.encode(password);
        a.role = role;
        a.enabled = true;
        accounts.insert(a);
        return a;
    }

    private void limit(String name, int max) {
        String key = "mr:limit:" + name;
        Long count = redis.opsForValue().increment(key);
        if (count != null && count == 1) redis.expire(key, Duration.ofMinutes(5));
        if (count != null && count > max)
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "操作频繁，请 5 分钟后再试");
    }

    private Session session(Account account) {
        var now = Instant.now();
        var id = UUID.randomUUID().toString();
        var claims = JwtClaimsSet.builder().issuer(SecurityConfig.ISSUER)
                .subject(account.id.toString()).issuedAt(now).expiresAt(now.plus(SESSION_LIFETIME))
                .id(id).claim("role", account.role).build();
        var jwt = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims));
        redis.opsForValue().set(SecurityConfig.SESSION + id, account.id.toString(), SESSION_LIFETIME);
        return new Session(jwt.getTokenValue(), account.view());
    }
}
