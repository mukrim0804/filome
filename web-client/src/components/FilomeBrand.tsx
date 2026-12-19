import horizontalDarkUrl from "../assets/brand/filome-horizontal-tonal-dark.svg";
import horizontalLightUrl from "../assets/brand/filome-horizontal-tonal-light.svg";
import symbolDarkUrl from "../assets/brand/filome-symbol-tonal-dark.svg";
import symbolLightUrl from "../assets/brand/filome-symbol-tonal-light.svg";

interface FilomeBrandProps {
  variant: "horizontal" | "symbol";
  theme: "light" | "dark";
  height?: number;
}

export function FilomeBrand({ variant, theme, height }: FilomeBrandProps) {
  const src =
    variant === "horizontal"
      ? theme === "dark"
        ? horizontalDarkUrl
        : horizontalLightUrl
      : theme === "dark"
        ? symbolDarkUrl
        : symbolLightUrl;

  const resolvedHeight = height ?? (variant === "horizontal" ? 34 : 30);

  return (
    <img
      src={src}
      alt="FILOME"
      draggable={false}
      style={{
        height: resolvedHeight,
        width: "auto",
        display: "block",
        flexShrink: 0,
      }}
    />
  );
}
