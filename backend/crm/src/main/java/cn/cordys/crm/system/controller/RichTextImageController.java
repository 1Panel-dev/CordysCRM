package cn.cordys.crm.system.controller;

import cn.cordys.crm.system.service.RichTextImageService;
import jakarta.annotation.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/rich-text/image")
public class RichTextImageController {
    @Resource
    private RichTextImageService richTextImageService;

    @PostMapping("/upload")
    public RichTextImageService.UploadResponse upload(@RequestParam MultipartFile file,
            @RequestParam String formId, @RequestParam String fieldId,
            @RequestParam(required = false) String resourceId) {
        return richTextImageService.upload(file, formId, fieldId, resourceId);
    }

    @GetMapping("/preview/{id}")
    public ResponseEntity<org.springframework.core.io.Resource> preview(@PathVariable String id) {
        return richTextImageService.preview(id);
    }
}
