export function imageProblem(file: Pick<File, 'type' | 'size'>) {
  if (!['image/png', 'image/jpeg'].includes(file.type)) return '截图仅支持 PNG 或 JPG 格式。'
  if (!file.size) return '截图内容为空，请重新选择。'
  if (file.size > 5 * 1024 * 1024) return '截图超过 5 MB，请裁剪后再试。'
  return ''
}

// Ignore ordinary text paste and leave other form fields, such as draft titles, alone.
export function pastedScreenshot(files: FileList | undefined, otherField: boolean) {
  if (otherField || !files) return
  return Array.from(files).find(file => file.type.startsWith('image/'))
}
