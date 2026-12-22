package com.adscale.service;

import com.adscale.common.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;

/**
 * 正式刺激图卡只存放在部署机本地受控目录（app.cards.dir），不入仓库与云端；
 * 填写端经邀请码校验后读取，文件缺失时由前端显示占位卡。
 */
@Service
@Slf4j
public class ScaleCardService {

    private static final List<String> EXTS = List.of(".png", ".jpg", ".jpeg", ".webp");
    private static final Map<String, String> CONTENT_TYPES = Map.of(
            ".png", "image/png",
            ".jpg", "image/jpeg",
            ".jpeg", "image/jpeg",
            ".webp", "image/webp");

    private final Path baseDir;

    public ScaleCardService(@Value("${app.cards.dir:../assets/scale-cards}") String dir) {
        this.baseDir = Paths.get(dir).toAbsolutePath().normalize();
    }

    public CardFile find(String cardNo) {
        if (cardNo == null || !cardNo.matches("\\d{1,4}")) {
            throw BusinessException.badRequest("VALIDATION_FAILED", "图卡编号不合法");
        }
        for (String ext : EXTS) {
            Path file = baseDir.resolve(cardNo + ext).normalize();
            if (!file.startsWith(baseDir) || !Files.isRegularFile(file)) {
                continue;
            }
            try {
                return new CardFile(Files.readAllBytes(file), CONTENT_TYPES.get(ext));
            } catch (IOException e) {
                log.warn("读取图卡失败: {}", file, e);
                break;
            }
        }
        throw BusinessException.notFound("图卡文件不存在");
    }

    public record CardFile(byte[] bytes, String contentType) {
    }
}
