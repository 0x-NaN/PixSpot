import { useEffect, useRef } from "react";
import { drawPropPreview } from "../room-textures";
import { itemLabel } from "../room-items";

export function SpritePreview({ item, size = 42, label }: {
  item: string;
  size?: number;
  label?: string;
}) {
  const canvasRef = useRef<HTMLCanvasElement>(null);

  useEffect(() => {
    const canvas = canvasRef.current;
    const ctx = canvas?.getContext("2d");
    if (!canvas || !ctx) return;
    const start = performance.now();
    let frame = 0;

    const render = (now: number) => {
      ctx.clearRect(0, 0, canvas.width, canvas.height);
      drawPropPreview(ctx, item, size, now - start);
      if (now - start < 1800) frame = requestAnimationFrame(render);
    };

    frame = requestAnimationFrame(render);
    return () => cancelAnimationFrame(frame);
  }, [item, size]);

  return (
    <canvas
      ref={canvasRef}
      width={size}
      height={size}
      className="sprite-preview"
      style={{ width: size, height: size }}
      role="img"
      aria-label={label ?? itemLabel(item)}
    />
  );
}
