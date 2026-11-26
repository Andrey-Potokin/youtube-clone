const statusBtn = document.getElementById('status-btn');
const statusOut = document.getElementById('status-out');

statusBtn.addEventListener('click', async () => {
  statusOut.textContent = 'Запрос…';
  try {
    const res = await fetch('/api/v1/status');
    const data = await res.json();
    statusOut.textContent = JSON.stringify(data, null, 2);
  } catch (e) {
    statusOut.textContent = 'Ошибка: ' + e.message;
  }
});