// Reconcile an ambiguous response with the same key and the exact original body.
// Never retry ordinary validation, authorization or version errors.
export function createOnce() {
  let pending: { body: string; key: string } | undefined
  return async function submit<T>(body: string, send: (key: string) => Promise<T>): Promise<T> {
    if (pending && pending.body !== body)
      throw new Error('上次保存结果尚未确定，请先核对事项列表，或用原内容重试。')
    const request = pending ??= { body, key: crypto.randomUUID() }
    for (let attempt = 0; ; attempt++) {
      try {
        const result = await send(request.key)
        pending = undefined
        return result
      } catch (e) {
        if (!(e instanceof TypeError || e instanceof SyntaxError || e instanceof UnknownResult)) {
          pending = undefined
          throw e
        }
        if (attempt > 0)
          throw new Error('保存结果尚未确定，请检查网络后用原内容重试或查看事项列表。请勿另行新建。')
        await new Promise(resolve => setTimeout(resolve, 350))
      }
    }
  }
}
export class UnknownResult extends Error {}
