// Gmail relay for the two AICM verification flows. No user-supplied subject or body.
function doPost(e) {
  try {
    const raw = e.postData.contents;
    if (raw.length > 1500) throw Error();
    const {payload, signature} = JSON.parse(raw);
    if (typeof payload !== 'string' || typeof signature !== 'string' || signature.length !== 44) throw Error();
    const props = PropertiesService.getScriptProperties();
    const key = props.getProperty('AICM_MAIL_SECRET');
    if (!key || key.length < 32) throw Error();
    const mac = Utilities.computeHmacSha256Signature(payload, key, Utilities.Charset.UTF_8);
    const expected = Utilities.base64Encode(mac);
    let delta = 0;
    for (let i = 0; i < expected.length; i++) delta |= expected.charCodeAt(i) ^ signature.charCodeAt(i);
    if (delta !== 0) throw Error();
    const {time, nonce, to, purpose, code} = JSON.parse(payload);
    const now = Math.floor(Date.now() / 1000);
    if (!Number.isInteger(time) || Math.abs(time - now) > 90) throw Error();
    if (typeof nonce !== 'string' || !/^[a-f0-9-]{36}$/.test(nonce)) throw Error();
    if (typeof code !== 'string' || !/^[0-9]{6}$/.test(code)) throw Error();
    if (typeof to !== 'string' || to.length > 254 || !/^[a-z0-9._%+-]+@[a-z0-9.-]+\.[a-z]{2,63}$/i.test(to)) throw Error();
    if (purpose !== 'BIND' && purpose !== 'RESET' && !(purpose === 'REMINDER' && code === '000000')) throw Error();
    const action = purpose === 'BIND' ? '绑定邮箱' : '重置密码';
    const recipient = Utilities.base64Encode(Utilities.computeHmacSha256Signature(to.toLowerCase(), key)).slice(0, 20);
    const lock = LockService.getScriptLock();
    lock.waitLock(3000);
    try {
      const rows = JSON.parse(props.getProperty('AICM_LIMIT') || '[]').filter(r => r[0] > now - 86400);
      const recent = rows.filter(r => r[2] === recipient);
      if (rows.length >= 60 || rows.some(r => r[1] === nonce) || recent.length >= 8 ||
          recent.some(r => r[3] === purpose && r[0] > now - 55)) throw Error();
      if (purpose === 'REMINDER' && (rows.filter(r => r[3] === purpose).length >= 20 ||
          recent.some(r => r[3] === purpose && r[0] > now - 3600))) throw Error();
      rows.push([now, nonce, recipient, purpose]);
      props.setProperty('AICM_LIMIT', JSON.stringify(rows));
    } finally {
      lock.releaseLock();
    }
    if (purpose === 'REMINDER') {
      MailApp.sendEmail(to, 'AICM 事项提醒',
        '有事项即将截止或已逾期，请登录 AICM 消息中心查看。可以在提醒设置中关闭邮件。',
        {name: 'AICM'});
      return ContentService.createTextOutput('AICM_SENT');
    }
    MailApp.sendEmail(to, 'AICM ' + action + '验证码',
      '你正在' + action + '。验证码为 ' + code + '，5 分钟内有效，仅限使用一次。请勿转发。若非本人操作，请忽略此邮件。',
      {name: 'AICM'});
    return ContentService.createTextOutput('AICM_SENT');
  } catch (ignored) {
    return ContentService.createTextOutput('AICM_REJECTED');
  }
}
