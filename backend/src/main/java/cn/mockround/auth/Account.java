package cn.mockround.auth;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.fasterxml.jackson.annotation.JsonIgnore;

public class Account {
    @TableId(type = IdType.AUTO)
    public Long id;
    public String username;
    public String displayName;
    @JsonIgnore public String passwordHash;
    public String role;
    public Boolean enabled;

    public record View(long id, String username, String displayName, String role, boolean enabled) {}

    public View view() {
        return new View(id, username, displayName, role, enabled);
    }
}
