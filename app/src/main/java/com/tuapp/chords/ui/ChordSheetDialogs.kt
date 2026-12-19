Column(modifier = Modifier.padding(vertical = 8.dp, horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    RhythmGlyph(
        symbol = sym,
        color = MaterialTheme.colorScheme.onSurface,
        fontSize = 24.sp,
        hasDot = false,
        modifier = Modifier.size(30.dp)
    )
    Text(sym.label, fontSize = 9.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
