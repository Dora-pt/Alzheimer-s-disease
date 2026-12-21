package com.adscale.mapper;

import com.adscale.entity.SysUser;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

public interface SysUserMapper extends BaseMapper<SysUser> {

    @Select("SELECT id, username, password_hash, real_name, site_id, status, last_login_at "
            + "FROM sys_user WHERE username = #{username} LIMIT 1")
    SysUser selectByUsername(@Param("username") String username);

    @Select("SELECT r.role_code FROM user_role ur JOIN sys_role r ON r.id = ur.role_id "
            + "WHERE ur.user_id = #{userId} ORDER BY r.role_code")
    List<String> selectRoleCodes(@Param("userId") String userId);

    @Select("SELECT id FROM sys_role WHERE role_code = #{roleCode} LIMIT 1")
    String selectRoleIdByCode(@Param("roleCode") String roleCode);

    @Select("SELECT id FROM site WHERE site_code = #{siteCode} AND status = 1 LIMIT 1")
    String selectActiveSiteIdByCode(@Param("siteCode") String siteCode);

    @Insert("INSERT INTO user_role (user_id, role_id) VALUES (#{userId}, #{roleId})")
    int insertUserRole(@Param("userId") String userId, @Param("roleId") String roleId);
}
