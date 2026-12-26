"""Deneme gecesinin hatası: detay sayfası türü olmayan içerikte çöker. Yalnız deneme dalına uygulanır (apex/gece-deneme-*), main'e girmez."""
import pathlib

p = pathlib.Path("app/src/main/java/com/iptvplayer/app/ui/Home.kt")
s = p.read_text()
iyi, kotu = "(c.genres.firstOrNull() ?: c.group).takeIf { it.isNotBlank() }?.let(::genreLabel)", "c.genres.first().ifBlank { c.group }.takeIf { it.isNotBlank() }?.let(::genreLabel)"
assert s.count(iyi) == 1
p.write_text(s.replace(iyi, kotu))
