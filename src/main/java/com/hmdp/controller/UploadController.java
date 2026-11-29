package com.hmdp.controller;

import com.hmdp.dto.Result;
import com.hmdp.utils.UserHolder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/upload")
public class UploadController {
    private static final Map<String, String> TYPES = Map.of(
            "image/jpeg", "jpg", "image/png", "png", "image/webp", "webp", "image/gif", "gif");
    private final Path root;

    public UploadController(@Value("${hmdp.upload-dir:./uploads}") String root) {
        this.root = Path.of(root).toAbsolutePath().normalize();
    }

    @PostMapping("/blog")
    public Result uploadImage(@RequestParam("file") MultipartFile image) throws IOException {
        String mime = image.getContentType();
        String extension = mime == null ? null : TYPES.get(mime);
        if (image.isEmpty() || image.getSize() > 5 * 1024 * 1024 || extension == null) {
            return Result.fail("请选择不超过 5 MB 的 JPG、PNG、WebP 或 GIF 图片");
        }
        String userPath = "blogs/" + UserHolder.getUser().getId() + "/";
        String name = UUID.randomUUID() + "." + extension;
        Files.createDirectories(root.resolve(userPath));
        image.transferTo(root.resolve(userPath + name));
        return Result.ok("/" + userPath + name);
    }

    @DeleteMapping("/blog")
    public Result deleteBlogImg(@RequestParam("name") String filename) throws IOException {
        // 仅接受系统为当前登录用户分配的文件名。
        String prefix = "/blogs/" + UserHolder.getUser().getId() + "/";
        if (!filename.startsWith(prefix) || !filename.substring(prefix.length())
                .matches("[a-f0-9-]{36}\\.(jpg|png|webp|gif)")) {
            return Result.fail("文件名无效或无权删除此图片");
        }
        Files.deleteIfExists(root.resolve(filename.substring(1)));
        return Result.ok();
    }
}
