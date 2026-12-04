package com.klu.attendance.vision.domain;

import com.klu.attendance.shared.domain.DomainAnnotations;

/**
 * VALUE OBJECT (CO1): Immutable pixel bounding box defining the cropped subject frame
 * produced by YOLO26 / RF-DETR + BoT-SORT before feeding Qwen3-VL 4B.
 */
@DomainAnnotations.ValueObject
public record BoundingBox(int x, int y, int width, int height) {

    public BoundingBox {
        if (x < 0 || y < 0) {
            throw new IllegalArgumentException("BoundingBox origin cannot be negative: (" + x + ", " + y + ")");
        }
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("BoundingBox width and height must be > 0, got: " + width + "x" + height);
        }
    }

    public String asCropTag() {
        return x + "," + y + "," + width + "," + height;
    }
}
